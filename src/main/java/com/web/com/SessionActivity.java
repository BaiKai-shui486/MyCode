package com.web.com;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

/**
 * 会话页：加载 http://127.0.0.1:port，剪贴板桥接、密码自动填充。
 */
public class SessionActivity extends Activity {

    public static final String EXTRA_PROFILE_ID = "extra_profile_id";
    private static final int REQ_FILE_CHOOSER = 1001;

    private WebView webView;
    private ClipboardManager clipboard;
    private ProfileStore store;
    private Profile profile;

    private ValueCallback<Uri[]> filePathCallback;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 沉浸式：隐藏系统状态栏，WebView 内容铺满整个屏幕
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
        applyImmersive();

        setContentView(R.layout.activity_session);

        store = new ProfileStore(this);
        clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);

        long id = getIntent().getLongExtra(EXTRA_PROFILE_ID, -1);
        profile = store.find(id);
        if (profile == null) {
            Toast.makeText(this, "配置不存在", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        webView = (WebView) findViewById(R.id.webView);
        setupWebView();

        webView.loadUrl("http://127.0.0.1:" + profile.port);
    }

    private void applyImmersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyImmersive();
        }
    }

    @SuppressLint("JavascriptInterface")
    private void setupWebView() {
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        // 本地回环，放行混合内容
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        webView.addJavascriptInterface(new ClipboardBridge(), "AndroidClipboard");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                fillPasswordIfLoginPage();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    Toast.makeText(SessionActivity.this,
                            "无法连接 127.0.0.1:" + profile.port + "，请确认 Termux 端口映射已开启",
                            Toast.LENGTH_LONG).show();
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;
                Intent intent;
                try {
                    intent = params.createIntent();
                } catch (Exception e) {
                    intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                }
                try {
                    startActivityForResult(intent, REQ_FILE_CHOOSER);
                } catch (Exception e) {
                    filePathCallback = null;
                    Toast.makeText(SessionActivity.this, "没有可用的文件选择器", Toast.LENGTH_SHORT).show();
                    return false;
                }
                return true;
            }
        });
    }

    /** 检测 code-server 登录页，自动填密码并自动提交；选择器失效时手动输入。 */
    private void fillPasswordIfLoginPage() {
        if (profile.password == null || profile.password.isEmpty()) return;
        runPasswordFill();
        // 登录页可能异步渲染出密码框，延迟重试两次
        webView.postDelayed(new Runnable() {
            @Override
            public void run() { runPasswordFill(); }
        }, 400);
        webView.postDelayed(new Runnable() {
            @Override
            public void run() { runPasswordFill(); }
        }, 900);
    }

    private void runPasswordFill() {
        if (webView == null) return;
        String js = "(function(){"
                + "var input=document.querySelector('input[type=\"password\"]');"
                + "if(!input)return;"
                + "var setter=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set;"
                + "setter.call(input," + jsString(profile.password) + ");"
                + "input.dispatchEvent(new Event('input',{bubbles:true}));"
                + "input.dispatchEvent(new Event('change',{bubbles:true}));"
                + "var form=input.form;"
                + "var btn=form?form.querySelector('button[type=submit],button:not([type])'):null;"
                + "if(btn){btn.click();}"
                + "else if(form){form.submit();}"
                + "else{"
                + "input.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));"
                + "input.dispatchEvent(new KeyboardEvent('keyup',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));"
                + "}"
                + "})();";
        webView.evaluateJavascript(js, null);
    }

    private void pasteIntoWebView() {
        if (clipboard == null || !clipboard.hasPrimaryClip()) return;
        CharSequence text = clipboard.getPrimaryClip().getItemAt(0).coerceToText(this);
        if (text == null) return;
        String js = "(function(){"
                + "var el=document.activeElement||document.querySelector('textarea,input,[contenteditable=\"true\"]');"
                + "if(!el)return;"
                + "var text=" + jsString(text.toString()) + ";"
                + "if(el.isContentEditable){el.innerText=el.innerText+text;}"
                + "else{var setter=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set;"
                + "setter.call(el,el.value+text);}"
                + "el.dispatchEvent(new Event('input',{bubbles:true}));})();";
        webView.evaluateJavascript(js, null);
    }

    private void copyFromWebView() {
        webView.evaluateJavascript("window.getSelection().toString()", new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (value == null) return;
                String text = value;
                if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
                    text = text.substring(1, text.length() - 1);
                }
                text = text.trim();
                if (text.isEmpty()) return;
                clipboard.setPrimaryClip(ClipData.newPlainText("code-server", text));
                Toast.makeText(SessionActivity.this, "已复制", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private class ClipboardBridge {
        @JavascriptInterface
        public String read() {
            if (clipboard == null || !clipboard.hasPrimaryClip()) return "";
            CharSequence t = clipboard.getPrimaryClip().getItemAt(0).coerceToText(SessionActivity.this);
            return t == null ? "" : t.toString();
        }

        @JavascriptInterface
        public void write(String text) {
            if (text != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("code-server", text));
            }
        }
    }

    private static String jsString(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE_CHOOSER) {
            if (filePathCallback != null) {
                Uri[] results = null;
                if (resultCode == Activity.RESULT_OK && data != null) {
                    if (data.getClipData() != null) {
                        int count = data.getClipData().getItemCount();
                        results = new Uri[count];
                        for (int i = 0; i < count; i++) {
                            results[i] = data.getClipData().getItemAt(i).getUri();
                        }
                    } else if (data.getData() != null) {
                        results = new Uri[]{data.getData()};
                    }
                }
                filePathCallback.onReceiveValue(results);
                filePathCallback = null;
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.loadUrl("about:blank");
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
