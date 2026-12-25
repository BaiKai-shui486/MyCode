# MyCode

把远程 `code-server` 装进手机的 Android 壳应用：一个原生 WebView 容器，本机保存多套 code-server 配置（端口 + 密码 + 头像），点击即打开 `http://127.0.0.1:<端口>`，自动完成登录页密码填充，并做剪贴板与文件选择桥接。

纯 Android Framework 实现，**零第三方依赖**，不使用 AppCompat、Kotlin、网络库，也**不使用 Gradle**——构建全靠根目录的 `build.sh` 调 SDK 工具链。

## 前置准备

应用本身只是个浏览器壳，跑 code-server 的环境要你先备好。前两步都要做，第 3 步按你的场景二选一。

### 1. 安装 Termux

Termux 是 Android 上的终端环境，APK 从官方 GitHub Releases 下载：

- 仓库：<https://github.com/termux/termux-app>
- 下载：<https://github.com/termux/termux-app/releases>

**别装 Google Play 上的 Termux**：那个版本已停止维护，与 GitHub / F-Droid 版本互不兼容，混装会出现包依赖错乱。Android 7 及以上选 `apt-android-7` 变体的 APK（Android 5 / 6 用 `apt-android-5`）。

### 2. 在 Termux 里配 SSH 与 code-server

```bash
pkg update -y && pkg upgrade -y

# SSH 服务：Termux 的 sshd 默认监听 8022，不是 22
pkg install openssh -y
passwd          # 给当前 Termux 用户设密码
whoami          # 记下用户名，形如 u0_a123
sshd            # 启动（第一次会提示生成本机密钥）

# code-server：走 TUR 源，比 npm 全局装稳，不会有 glibc 兼容问题
pkg install tur-repo -y
pkg install code-server -y
code-server     # 前台启动，默认监听 127.0.0.1:8080
```

code-server 的登录密码写在 `~/.config/code-server/config.yaml` 里，首次启动自动生成，原样填进应用的密码栏即可。

### 3. 让手机能连到 code-server

**情况 A：code-server 就跑在手机本机的 Termux 里**

最省事，不需要隧道。应用里端口填 `8080`，进会话直接可用。

**情况 B：code-server 跑在另一台电脑或服务器上**

用 Tailscale 把两台设备拉进同一个虚拟内网，跨 NAT、不需要公网 IP 和端口映射，走 P2P 直连（打不通时自动中转）：

- 手机端：<https://tailscale.com/download/android>（要求 Android 8.0 及以上）
- 电脑端：<https://tailscale.com/download>

两端登录同一账号，在控制台或 `tailscale ip` 里拿到那台机器的 `100.x.y.z` 地址，然后在 Termux 里建隧道：

```bash
ssh -L 8080:localhost:8080 user@100.x.y.z
```

这样一来手机的 `127.0.0.1:8080` 就指向远端 code-server 的 8080 端口，应用里端口仍填 `8080`。应用只认 `127.0.0.1`，所以「Tailscale + ssh -L」这套组合是远程场景的必要条件，没法直接把 `100.x` 填进应用。

## 使用说明

### 1. 新增一条配置

点右上角「新增」，弹出配置框：

<img src="img/1.webp" width="360">

- **头像**：点头像那一行可从相册选图，进入裁剪页后单指拖动取景、双指缩放，确认后裁成方形存进应用私有目录；不选则用内置默认头像。
- **名称**：只用于列表展示，不参与连接。
- **端口**：1024–65535。情况 A 填 code-server 的监听端口（默认 `8080`），情况 B 填 `ssh -L` 映射到本机的那个端口。
- **密码**：code-server 的登录密码；留空则不做自动填充，进页面后手动输入。

点「保存」后配置立刻出现在列表里，卡片第二行固定显示 `127.0.0.1:<端口>`，可以加多条（如 8080、8081 各对应一台机器）。

### 2. 进入会话

点任意卡片即全屏打开 `http://127.0.0.1:<端口>`，状态栏隐藏、WebView 铺满屏幕。若目标是 code-server 登录页，应用会自动写入密码并提交表单，并在 400ms、900ms 各重试一次以适配异步渲染的登录框；仍没成功就手动输入。返回键优先回退网页历史，退到底才退出会话，退出时会主动销毁 WebView。

### 3. 长按卡片：编辑 / 删除

<img src="img/2.webp" width="360">

长按任一卡片弹出「编辑」「删除」。编辑复用新增对话框，名称、端口、密码、头像都能改；删除会立即移除该条配置，没有二次确认，注意别误触。

### 4. 右上角问号：内置说明

<img src="img/3.webp" width="360">

顶栏的 `?` 弹出内置使用说明和 `ssh -L` 命令示例，点气泡以外的任意位置关闭。忘了端口怎么映射时可以直接看这里。

## 工作原理

应用固定连 `127.0.0.1:<端口>`，自己不做转发，也不支持填远端 IP——这是它能保持几百 KB 的原因，代价是远端服务必须被映射到手机的本机回环地址：

```
手机 WebView  →  http://127.0.0.1:8080  →  ssh -L 隧道  →  远端 code-server
```

映射靠「前置准备」第 3 步的 `ssh -L` 完成；code-server 直接跑在手机 Termux 里时则不需要隧道。隧道没起来时，应用会提示「无法连接 127.0.0.1:<端口>，请确认 Termux 端口映射已开启」。

## 构建

打包走 `build.sh`，直接调用 SDK 工具链，不需要 Gradle：

```bash
./build.sh
```

脚本按六步执行：`aapt` 生成 `R.java` → `javac` 编译 → `d8` 转 dex → `aapt` 打包资源 → `zipalign` 对齐 → `apksigner` 签名，产物为 `build/apk/MyCode-1.0.apk`。

脚本会自动在 SDK 里取已安装的最高版本 `build-tools` 与 `platform`，所以换机器、升级 SDK 都不用改脚本。可覆盖的环境变量：

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `ANDROID_SDK` | `$ANDROID_HOME`，再退回 `/usr/lib/android-sdk` | SDK 根目录 |
| `BUILD_TOOLS` | 自动探测最高版本 | 例如 `/usr/lib/android-sdk/build-tools/36.0.0` |
| `PLATFORM` | 自动探测最高版本 | 例如 `/usr/lib/android-sdk/platforms/android-36` |
| `KEYSTORE` / `KS_ALIAS` / `KS_PASS` | `keystore/debug.keystore` / `androiddebug` / `android` | 签名密钥库，不存在时脚本用 `keytool` 自动生成 |

仓库里不含任何签名材料：首次运行 `./build.sh` 时会自动生成一枚身份中性的调试证书（`CN=Android Debug, O=Android, C=US`），放在 `keystore/` 下并已被 `.gitignore` 排除。也就是说克隆下来一条命令就能出包，但产物只适合本地安装，不能用于发布分发。

只依赖 JDK 9+ 的 `javac`（脚本用 `--release 8` 编译），不再需要单独的 `ecj.jar`。

**版本号只在 `build.sh` 顶部改**：`VERSION_NAME`、`VERSION_CODE`、`MIN_SDK`、`TARGET_SDK`，脚本通过 `aapt --version-name / --version-code / --min-sdk-version / --target-sdk-version` 注入 APK，这是唯一的版本来源。

## 目录结构

```
MyCode/
├── README.md
├── .gitignore                  # 排除 build/、keystore/、APK
├── build.sh                    # 打包脚本（aapt + javac + d8 + zipalign + apksigner）
├── img/                        # 使用说明里的界面截图 1–3（1080px 无损 WebP）
├── keystore/                   # 首次打包自动生成的调试签名，不入库
└── src/main/
    ├── AndroidManifest.xml
    ├── java/com/web/com/
    │   ├── MainActivity.java              # 列表页：增删改配置、帮助气泡、头像选择
    │   ├── SessionActivity.java           # 会话页：WebView、密码填充、剪贴板、文件选择
    │   ├── CropActivity.java              # 头像裁剪页
    │   ├── CropView.java                  # 自绘裁剪视图（拖动 / 双指缩放）
    │   ├── Profile.java                   # 配置数据模型
    │   └── ProfileStore.java              # SharedPreferences + AES/GCM 存储
    └── res/
        ├── layout/     # 列表、会话、裁剪、配置对话框、帮助气泡、列表项
        ├── drawable/   # 纸感底纹、卡片、手绘按钮、输入框、帮助图标 + ic_default_avatar.png（默认头像）
        ├── values/     # 中文字符串与两套主题
        └── mipmap-xxxhdpi/ic_launcher.png   # 应用图标
```

源码不带 `app/` 模块前缀，`src/main` 直接位于根目录，所以**这个工程不能用 Android Studio 直接打开**，只能用 `build.sh`。

## 数据与权限

- 配置存放在 `SharedPreferences` 的 `code_server_profiles` 中，密钥在 `code_server_crypto` 中。
- 自定义头像保存在应用私有目录 `files/avatars/avatar_<时间戳>.jpg`。
- 只申请 `INTERNET`、`ACCESS_NETWORK_STATE` 两个权限；选图走系统文件选择器返回的 content URI，不需要存储权限。
- 配置了 `usesCleartextTraffic="true"` 以放行回环地址的 http 访问。

## 素材与版权

应用内内置的默认头像 `res/drawable/ic_default_avatar.png`、应用图标 `res/mipmap-xxxhdpi/ic_launcher.png`，以及 `img/` 下三张界面截图中的插画素材，均为网络上流传的二次元图片，**版权归原作者所有**，此处仅作功能演示之用，不含任何商业用途。若原作者认为不妥，提 issue 或联系仓库维护者，会立即移除并替换为原创素材。

代码部分（`build.sh`、`src/main/java`、`res/layout`、`res/drawable` 下的 XML、`res/values`）为自己编写。

## 已知问题

- 目录不是 Gradle 标准布局，若将来想回到 Android Studio / Gradle 构建，需要重新补 `settings.gradle`、模块 `build.gradle` 和 `local.properties`。
- 调试证书由 `build.sh` 首次运行时生成：删掉 `keystore/`、换机器或换用户重新打包，都会得到一枚新证书。新旧证书签名不同，覆盖安装会报「应用未安装」，需要先卸载旧版。想固定签名就把 `keystore/` 备份好，或用自己的 keystore 通过 `KEYSTORE` 环境变量指过去。

## 版本

versionName 1.0 / versionCode 1，minSdk 24 / targetSdk 34，包名 `com.web.com`，应用名与 `build.sh` 中的 `APP_NAME` 均为 MyCode。
