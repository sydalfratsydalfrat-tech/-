package com.fastteck.converter;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.webkit.WebViewAssetLoader;

import java.io.OutputStream;

public class MainActivity extends Activity {
    private static final int REQ_FILE = 1001;
    private WebView web;
    private ValueCallback<Uri[]> filePathCallback;

    // حالة الحفظ الجاري
    private OutputStream out;
    private Uri outUri;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false);

        web.addJavascriptInterface(new Bridge(), "Android");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return loader.shouldInterceptRequest(r.getUrl());
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = cb;
                try {
                    startActivityForResult(p.createIntent(), REQ_FILE);
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }
        });

        // تنزيل ملفات blob: (الفيديو الناتج)
        web.setDownloadListener((url, ua, cd, mime, len) -> {
            if (url != null && url.startsWith("blob:")) saveBlob(url);
        });

        web.loadUrl("https://appassets.androidplatform.net/assets/index.html");
    }

    private void saveBlob(String blobUrl) {
        String js = "(async()=>{try{"
                + "const r=await fetch('" + blobUrl + "');const bl=await r.blob();"
                + "Android.begin();"
                + "const C=3*1024*1024;"
                + "for(let o=0;o<bl.size;o+=C){"
                + "const d=await new Promise((res,rej)=>{const f=new FileReader();"
                + "f.onload=()=>res(f.result.split(',')[1]);f.onerror=rej;f.readAsDataURL(bl.slice(o,o+C));});"
                + "Android.chunk(d);}"
                + "Android.end();"
                + "}catch(e){Android.fail(String(e));}})();";
        web.evaluateJavascript(js, null);
    }

    private class Bridge {
        @JavascriptInterface
        public void begin() {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, "tiktok-" + System.currentTimeMillis() + ".mp4");
                v.put(MediaStore.Downloads.MIME_TYPE, "video/mp4");
                v.put(MediaStore.Downloads.IS_PENDING, 1);
                outUri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                out = getContentResolver().openOutputStream(outUri);
            } catch (Exception e) {
                fail(e.toString());
            }
        }

        @JavascriptInterface
        public void chunk(String b64) {
            try {
                if (out != null) out.write(Base64.decode(b64, Base64.DEFAULT));
            } catch (Exception e) {
                fail(e.toString());
            }
        }

        @JavascriptInterface
        public void end() {
            try {
                if (out != null) out.close();
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.IS_PENDING, 0);
                getContentResolver().update(outUri, v, null, null);
                out = null;
                toast("تم حفظ الفيديو في مجلد التنزيلات (Downloads)");
            } catch (Exception e) {
                fail(e.toString());
            }
        }

        @JavascriptInterface
        public void fail(String msg) {
            try { if (out != null) out.close(); } catch (Exception ignored) {}
            try { if (outUri != null) getContentResolver().delete(outUri, null, null); } catch (Exception ignored) {}
            out = null;
            toast("تعذّر الحفظ: " + msg);
        }
    }

    private void toast(final String m) {
        runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE && filePathCallback != null) {
            filePathCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            filePathCallback = null;
        } else {
            super.onActivityResult(req, res, data);
        }
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
}
