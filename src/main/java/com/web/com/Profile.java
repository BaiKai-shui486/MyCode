package com.web.com;

/**
 * 一条 code-server 配置。
 * name 仅作展示，不参与连接；实际地址固定为 http://127.0.0.1:port。
 * avatar 为自定义头像私有文件路径；为空时使用内置默认头像。
 */
public class Profile {

    public long id;
    public String name;
    public int port;
    public String password;
    public String avatar;

    public Profile(long id, String name, int port, String password, String avatar) {
        this.id = id;
        this.name = name;
        this.port = port;
        this.password = password;
        this.avatar = avatar == null ? "" : avatar;
    }
}
