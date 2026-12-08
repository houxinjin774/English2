package io.github.houxinjin774.english2;

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowInsets;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONTokener;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

public final class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String PAGE_PATH = "/assets/kaoyan-english.html";
    private static final String APP_URL = "https://" + HOST + PAGE_PATH;
    private static final String YOUDAO_HOST = "dict.youdao.com";
    private static final String YOUDAO_RESULT_PATH = "/result";
    private static final Uri EXPORT_COMMAND = Uri.parse("english2://export-backup");
    private static final int OPEN_BACKUP = 1;
    private static final int SAVE_BACKUP = 2;
    private static final int EXPORT_CHUNK = 32 * 1024;
    private static final int MAX_EXPORT_SIZE = 16 * 1024 * 1024;
    private static final String EXPORT_FILE_STATE = "english2.exportFile";
    private static final String EXPORT_FILE_PREFIX = "english2-export-";

    private WebView webView;
    private Runnable unregisterBack;
    private boolean handlingBack;
    private ValueCallback<Uri[]> openCallback;
    private volatile Uri selectedBackup;
    private boolean exportBusy;
    private File pendingExport;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        restorePendingExport(savedInstanceState);
        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        webView.setWebViewClient(new AppClient());
        webView.setWebChromeClient(new BackupFileChooser());

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xfff4f4f5);
        root.addView(webView, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        if (Build.VERSION.SDK_INT < 26) getWindow().setNavigationBarColor(0xff18181b);
        if (Build.VERSION.SDK_INT >= 33) unregisterBack = SystemBack.register(this, this::handleBack);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                Insets keyboard = insets.getInsets(WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right,
                        Math.max(bars.bottom, keyboard.bottom));
                return WindowInsets.CONSUMED;
            });
            root.requestApplyInsets();
        }
        webView.loadUrl(APP_URL);
    }

    @TargetApi(33)
    private static final class SystemBack {
        static Runnable register(Activity activity, Runnable action) {
            OnBackInvokedDispatcher dispatcher = activity.getOnBackInvokedDispatcher();
            OnBackInvokedCallback callback = action::run;
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            return () -> dispatcher.unregisterOnBackInvokedCallback(callback);
        }
    }

    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        if (handlingBack) return;
        if (webView == null || webView.getUrl() == null || !isAppPage(Uri.parse(webView.getUrl()))) {
            super.onBackPressed();
            return;
        }
        handlingBack = true;
        webView.evaluateJavascript("typeof window.english2HandleBack === 'function'"
                + " && window.english2HandleBack() === true", handled -> {
            handlingBack = false;
            if (!"true".equals(handled) && !isFinishing() && !isDestroyed()) super.onBackPressed();
        });
    }

    private void restorePendingExport(Bundle state) {
        if (state == null) return;
        String name = state.getString(EXPORT_FILE_STATE);
        if (name == null || !name.matches(EXPORT_FILE_PREFIX + "[0-9]+\\.json")) return;
        File saved = new File(getCacheDir(), name);
        if (saved.isFile()) {
            pendingExport = saved;
            exportBusy = true;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (pendingExport != null) state.putString(EXPORT_FILE_STATE, pendingExport.getName());
    }

    private static boolean isAppOrigin(Uri url) {
        return "https".equals(url.getScheme()) && HOST.equals(url.getAuthority());
    }

    private static boolean isAppPage(Uri url) {
        return isAppOrigin(url) && PAGE_PATH.equals(url.getEncodedPath());
    }

    private static boolean isLocalFrame(Uri url) {
        return "about:srcdoc".equals(url.toString()) || "about:blank".equals(url.toString());
    }

    private static String youdaoWord(Uri url) {
        if (!"https".equals(url.getScheme()) || !YOUDAO_HOST.equals(url.getEncodedAuthority())
                || !YOUDAO_RESULT_PATH.equals(url.getEncodedPath()) || url.getEncodedFragment() != null) {
            return null;
        }
        String query = url.getEncodedQuery();
        if (query == null || query.length() > 256 || query.split("&", -1).length != 2) return null;
        String word = url.getQueryParameter("word");
        if (!"en".equals(url.getQueryParameter("lang")) || word == null || word.length() > 80
                || !word.matches("[a-z]+(?:'[a-z]+)*")) return null;
        return word;
    }

    private void openYoudao(String word) {
        Uri url = new Uri.Builder().scheme("https").authority(YOUDAO_HOST).path(YOUDAO_RESULT_PATH)
                .appendQueryParameter("word", word).appendQueryParameter("lang", "en").build();
        Intent intent = new Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException error) {
            message("无法打开有道词典，请检查系统浏览器");
        }
    }

    private final class AppClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            if (!request.isForMainFrame()) return !isLocalFrame(url);
            if (EXPORT_COMMAND.equals(url)) {
                if (view.getUrl() != null && isAppPage(Uri.parse(view.getUrl()))) startExport();
                return true;
            }
            if (isAppPage(url)) return false;
            String currentPage = view.getUrl();
            if (request.hasGesture() && !request.isRedirect() && "GET".equals(request.getMethod())
                    && currentPage != null && isAppPage(Uri.parse(currentPage))) {
                String word = youdaoWord(url);
                if (word != null) openYoudao(word);
            }
            return true;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            if (isAppOrigin(url)) return serveAsset(url, request.getMethod());
            if (isLocalFrame(url) || url.equals(selectedBackup)) return null;
            if (!request.isForMainFrame() && "GET".equals(request.getMethod())
                    && "https".equals(url.getScheme()) && YOUDAO_HOST.equals(url.getAuthority())
                    && "/suggest".equals(url.getEncodedPath())) return null;
            return errorResponse(403, "Forbidden");
        }
    }

    private WebResourceResponse serveAsset(Uri url, String method) {
        if (!"GET".equals(method)) return errorResponse(405, "Method Not Allowed");
        String path = url.getEncodedPath();
        if (path == null) return errorResponse(404, "Not Found");
        String asset;
        String mimeType;
        String encoding = "UTF-8";
        switch (path) {
            case PAGE_PATH:
                asset = "kaoyan-english.html";
                mimeType = "text/html";
                break;
            case "/assets/manifest.json":
                asset = "manifest.json";
                mimeType = "application/manifest+json";
                break;
            case "/assets/icon-192.png":
            case "/assets/icon-512.png":
            case "/assets/icon-maskable-512.png":
                asset = url.getLastPathSegment();
                mimeType = "image/png";
                encoding = null;
                break;
            default:
                return errorResponse(404, "Not Found");
        }
        try {
            return new WebResourceResponse(mimeType, encoding, getAssets().open("web/" + asset));
        } catch (IOException error) {
            return errorResponse(404, "Not Found");
        }
    }

    private static WebResourceResponse errorResponse(int status, String reason) {
        return new WebResourceResponse("text/plain", "UTF-8", status, reason,
                Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private final class BackupFileChooser extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                FileChooserParams params) {
            if (openCallback != null || exportBusy) {
                callback.onReceiveValue(null);
                return true;
            }
            openCallback = callback;
            selectedBackup = null;
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{"application/json", "text/plain", "application/octet-stream"});
            try {
                startActivityForResult(intent, OPEN_BACKUP);
            } catch (ActivityNotFoundException error) {
                openCallback = null;
                callback.onReceiveValue(null);
                message("找不到可用的文件选择器");
            }
            return true;
        }
    }

    private void startExport() {
        if (exportBusy || openCallback != null) return;
        exportBusy = true;
        String script = "(function(){var p=window.english2PendingBackup;"
                + "delete window.english2PendingBackup;"
                + "if(!p||typeof p.filename!=='string'||typeof p.contents!=='string')return null;"
                + "window.english2NativeExport=p.contents;return [p.filename,p.contents.length];})()";
        webView.evaluateJavascript(script, result -> {
            try {
                if (result == null) throw new JSONException("No backup metadata");
                JSONArray metadata = new JSONArray(result);
                String filename = metadata.getString(0);
                int size = metadata.getInt(1);
                if (size <= 0 || size > MAX_EXPORT_SIZE) {
                    finishExport("备份大小超出可导出范围");
                    return;
                }
                if (!filename.matches("[\\p{L}\\p{N}._-]{1,100}\\.json")) filename = "English2-backup.json";
                readExportChunk(filename, size, new StringBuilder(size));
            } catch (JSONException error) {
                finishExport("无法读取备份数据，请重试");
            }
        });
    }

    private void readExportChunk(String filename, int size, StringBuilder contents) {
        if (webView == null) return;
        int start = contents.length();
        if (start == size) {
            webView.evaluateJavascript("delete window.english2NativeExport", null);
            stageExport(filename, contents.toString());
            return;
        }
        int end = Math.min(start + EXPORT_CHUNK, size);
        webView.evaluateJavascript("window.english2NativeExport.slice(" + start + "," + end + ")", result -> {
            try {
                if (result == null) throw new JSONException("No backup data");
                Object chunk = new JSONTokener(result).nextValue();
                if (!(chunk instanceof String) || ((String) chunk).length() != end - start) {
                    finishExport("无法读取完整备份，请重试");
                    return;
                }
                contents.append((String) chunk);
                readExportChunk(filename, size, contents);
            } catch (JSONException error) {
                finishExport("无法读取完整备份，请重试");
            }
        });
    }

    private void stageExport(String filename, String contents) {
        new Thread(() -> {
            File snapshot = null;
            try {
                snapshot = File.createTempFile(EXPORT_FILE_PREFIX, ".json", getCacheDir());
                try (OutputStreamWriter writer = new OutputStreamWriter(
                        new FileOutputStream(snapshot), StandardCharsets.UTF_8)) {
                    writer.write(contents);
                }
            } catch (IOException error) {
                if (snapshot != null) snapshot.delete();
                runOnUiThread(() -> finishExport("暂存备份失败，请重试"));
                return;
            }
            File staged = snapshot;
            runOnUiThread(() -> showExportPicker(filename, staged));
        }, "backup-stage").start();
    }

    private void showExportPicker(String filename, File snapshot) {
        if (isFinishing() || isDestroyed()) {
            snapshot.delete();
            return;
        }
        pendingExport = snapshot;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, filename);
        try {
            startActivityForResult(intent, SAVE_BACKUP);
        } catch (ActivityNotFoundException error) {
            finishExport("找不到可用的文件保存位置");
        }
    }

    private void finishExport(String notice) {
        if (webView != null) webView.evaluateJavascript("delete window.english2NativeExport", null);
        if (pendingExport != null) pendingExport.delete();
        pendingExport = null;
        exportBusy = false;
        if (notice != null) message(notice);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Uri document = resultCode == RESULT_OK && data != null ? data.getData() : null;
        if (document != null && !"content".equals(document.getScheme())) document = null;
        if (requestCode == OPEN_BACKUP) {
            ValueCallback<Uri[]> callback = openCallback;
            openCallback = null;
            selectedBackup = callback != null ? document : null;
            if (callback != null) {
                callback.onReceiveValue(selectedBackup != null ? new Uri[]{selectedBackup} : null);
            }
            if (resultCode == RESULT_OK && selectedBackup == null) message("请重新选择要导入的 JSON 文件");
        } else if (requestCode == SAVE_BACKUP) {
            File snapshot = pendingExport;
            if (document != null && snapshot != null) {
                pendingExport = null;
                finishExport(null);
                writeExport(document, snapshot);
            } else {
                finishExport(resultCode == RESULT_OK ? "备份已失效，请重新导出" : null);
            }
        }
    }

    private void writeExport(Uri target, File snapshot) {
        new Thread(() -> {
            try (InputStream input = new FileInputStream(snapshot);
                    OutputStream output = getContentResolver().openOutputStream(target, "wt")) {
                if (output == null) throw new IOException("No output stream");
                byte[] buffer = new byte[16 * 1024];
                int bytesRead;
                while ((bytesRead = input.read(buffer)) != -1) output.write(buffer, 0, bytesRead);
            } catch (IOException | SecurityException error) {
                runOnUiThread(() -> message("保存备份失败，请重试"));
                return;
            } finally {
                snapshot.delete();
            }
            runOnUiThread(() -> message("已保存备份"));
        }, "backup-export").start();
    }

    private void message(String text) {
        if (!isFinishing() && !isDestroyed()) Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        if (unregisterBack != null) unregisterBack.run();
        if (openCallback != null) openCallback.onReceiveValue(null);
        if (isFinishing() && pendingExport != null) pendingExport.delete();
        if (webView != null) {
            ((FrameLayout) webView.getParent()).removeView(webView);
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
