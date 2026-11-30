package com.yipaozhangting.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 一炮涨停 · 安卓电视端
 * WebView 外壳 + 原生按键转发 + 原生更新引擎（GitHub / 国内镜像多线路）
 */
public class MainActivity extends Activity {

    /* ---- 更新线路 ---- */
    private static final String[] LINE_NAMES = {
            "国内镜像 · jsDelivr",
            "国内加速 · ghfast",
            "GitHub 直连 · raw",
            "GitHub Release"
    };

    private static final String APK_NAME = "yipaozhangting.apk";

    private WebView web;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences sp;

    private int lineIdx = 0;
    private String versionName = "1.0.0";
    private int versionCode = 1;
    private boolean busy = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sp = getSharedPreferences("ypzt", MODE_PRIVATE);
        lineIdx = sp.getInt("line", 0);
        if (lineIdx < 0 || lineIdx >= LINE_NAMES.length) lineIdx = 0;

        try {
            versionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            versionCode = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception ignored) {
        }

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 16) {
            s.setAllowFileAccessFromFileURLs(true);
            s.setAllowUniversalAccessFromFileURLs(true);
        }
        web.setBackgroundColor(0xFF070A0E);
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        web.addJavascriptInterface(new Bridge(), "YPZT");
        web.loadUrl("file:///android_asset/index.html");

        setContentView(web);
        hideSystemUi();
        web.requestFocus();

        if (repoBase() == null) {
            ui.postDelayed(new Runnable() {
                public void run() {
                    toast("按遥控器【菜单】键，填入你的 GitHub 仓库即可开启自动更新");
                }
            }, 2500);
        } else {
            ui.postDelayed(new Runnable() {
                public void run() {
                    doCheck(false);
                }
            }, 4000);
        }
    }

    private void hideSystemUi() {
        View v = getWindow().getDecorView();
        v.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    /* ==================== 按键转发 ==================== */

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();

        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            /* 菜单键：原生设置（更新 / 仓库） */
            if (code == KeyEvent.KEYCODE_MENU) {
                showMenu();
                return true;
            }
            if (e.getRepeatCount() == 0 || isRepeatable(code)) {
                String js = "window.__tvKey&&window.__tvKey(" + code + ")";
                try {
                    web.evaluateJavascript(js, null);
                } catch (Exception ignored) {
                }
            }
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private boolean isRepeatable(int code) {
        return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN;
    }

    /* ==================== JS 桥 ==================== */

    public class Bridge {
        @JavascriptInterface
        public String version() {
            return versionName;
        }

        @JavascriptInterface
        public void checkUpdate() {
            ui.post(new Runnable() {
                public void run() {
                    doCheck(true);
                }
            });
        }

        @JavascriptInterface
        public void openSettings() {
            ui.post(new Runnable() {
                public void run() {
                    showMenu();
                }
            });
        }
    }

    /* ==================== 更新引擎 ==================== */

    /** 返回 owner/repo，未配置返回 null */
    private String repoBase() {
        String v = sp.getString("repo", "");
        if (v == null) return null;
        v = v.trim();
        if (v.length() == 0) return null;
        v = v.replace("https://", "").replace("http://", "");
        v = v.replace("github.com/", "").replace("www.", "");
        while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
        if (v.endsWith(".git")) v = v.substring(0, v.length() - 4);
        if (v.indexOf('/') <= 0) return null;
        return v;
    }

    private String[] manifestUrls(String base) {
        String ts = String.valueOf(System.currentTimeMillis());
        return new String[]{
                "https://cdn.jsdelivr.net/gh/" + base + "@main/manifest.json?t=" + ts,
                "https://ghfast.top/https://raw.githubusercontent.com/" + base + "/main/manifest.json?t=" + ts,
                "https://raw.githubusercontent.com/" + base + "/main/manifest.json?t=" + ts
        };
    }

    private String[] apkUrls(String base) {
        String ts = String.valueOf(System.currentTimeMillis());
        String[] all = new String[]{
                "https://cdn.jsdelivr.net/gh/" + base + "@main/release/" + APK_NAME + "?t=" + ts,
                "https://ghfast.top/https://raw.githubusercontent.com/" + base + "/main/release/" + APK_NAME + "?t=" + ts,
                "https://raw.githubusercontent.com/" + base + "/main/release/" + APK_NAME + "?t=" + ts,
                "https://github.com/" + base + "/releases/latest/download/" + APK_NAME + "?t=" + ts
        };
        String[] out = new String[all.length];
        for (int i = 0; i < all.length; i++) {
            out[i] = all[(lineIdx + i) % all.length];
        }
        return out;
    }

    private void doCheck(final boolean manual) {
        if (busy) return;
        final String base = repoBase();
        if (base == null) {
            askRepo();
            return;
        }
        busy = true;
        if (manual) toast("正在检查更新…");

        new Thread(new Runnable() {
            public void run() {
                JSONObject found = null;
                String[] urls = manifestUrls(base);
                for (int i = 0; i < urls.length; i++) {
                    JSONObject o = httpJson(urls[i]);
                    if (o != null) {
                        found = o;
                        break;
                    }
                }
                final JSONObject info = found;
                busy = false;
                ui.post(new Runnable() {
                    public void run() {
                        if (info == null) {
                            if (manual) {
                                alert("检查更新失败",
                                        "连不上更新服务器。\n\n可以按【菜单】键换一条线路，或稍后再试。\n仓库：" + base);
                            }
                            return;
                        }
                        int vc = info.optInt("versionCode", 0);
                        String vn = info.optString("versionName", "?");
                        if (vc > versionCode) {
                            showUpdate(vn, info.optString("changelog", ""), vc);
                        } else if (manual) {
                            alert("已是最新版本",
                                    "当前版本 v" + versionName + "\n线路：" + LINE_NAMES[lineIdx]);
                        }
                    }
                });
            }
        }).start();
    }

    private void showUpdate(final String vn, final String log, final int vc) {
        String msg = "当前版本  v" + versionName + "\n"
                + "最新版本  v" + vn + "\n\n"
                + "更新内容：\n" + (log == null || log.length() == 0 ? "（暂无说明）" : log)
                + "\n\n下载线路：" + LINE_NAMES[lineIdx];

        new AlertDialog.Builder(this)
                .setTitle("发现新版本 v" + vn)
                .setMessage(msg)
                .setPositiveButton("立即更新", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        download();
                    }
                })
                .setNeutralButton("换线路", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        lineIdx = (lineIdx + 1) % LINE_NAMES.length;
                        sp.edit().putInt("line", lineIdx).apply();
                        ui.postDelayed(new Runnable() {
                            public void run() {
                                showUpdate(vn, log, vc);
                            }
                        }, 150);
                    }
                })
                .setNegativeButton("稍后", null)
                .show();
    }

    private void download() {
        final String base = repoBase();
        if (base == null) {
            askRepo();
            return;
        }
        if (busy) return;
        busy = true;

        final ProgressDialog pd = new ProgressDialog(this);
        pd.setTitle("正在下载更新");
        pd.setMessage(LINE_NAMES[lineIdx] + "\n0%");
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setMax(100);
        pd.setCancelable(false);
        pd.show();

        new Thread(new Runnable() {
            public void run() {
                String[] urls = apkUrls(base);
                File out = new File(getFilesDir(), "update.apk");
                String okLine = null;
                for (int i = 0; i < urls.length && okLine == null; i++) {
                    if (downloadOne(urls[i], out, pd)) {
                        okLine = urlName(i);
                    }
                }
                final boolean ok = okLine != null;
                final String line = okLine;
                busy = false;
                ui.post(new Runnable() {
                    public void run() {
                        try {
                            pd.dismiss();
                        } catch (Exception ignored) {
                        }
                        if (ok) {
                            toast("下载完成（" + line + "），开始安装");
                            install(new File(getFilesDir(), "update.apk"));
                        } else {
                            alert("下载失败",
                                    "四条线路都没连上。\n\n按【菜单】→「更换下载线路」可以切到国内镜像重试。");
                        }
                    }
                });
            }
        }).start();
    }

    private String urlName(int i) {
        return LINE_NAMES[(lineIdx + i) % LINE_NAMES.length];
    }

    private boolean downloadOne(String urlStr, File out, final ProgressDialog pd) {
        HttpURLConnection c = null;
        FileOutputStream fo = null;
        try {
            URL u = new URL(urlStr);
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "YPZT-TV/" + versionName);
            int code = c.getResponseCode();
            if (code != 200) return false;
            int total = c.getContentLength();
            InputStream in = new BufferedInputStream(c.getInputStream());
            fo = new FileOutputStream(out);
            byte[] buf = new byte[16384];
            int n, done = 0, last = -1;
            while ((n = in.read(buf)) > 0) {
                fo.write(buf, 0, n);
                done += n;
                if (total > 0) {
                    final int p = (int) (done * 100L / total);
                    if (p != last) {
                        last = p;
                        ui.post(new Runnable() {
                            public void run() {
                                pd.setProgress(p);
                                pd.setMessage(LINE_NAMES[lineIdx] + "\n" + p + "%");
                            }
                        });
                    }
                }
            }
            in.close();
            fo.flush();
            fo.close();
            fo = null;
            return out.length() > 10000;
        } catch (Exception e) {
            return false;
        } finally {
            try {
                if (fo != null) fo.close();
            } catch (Exception ignored) {
            }
            if (c != null) c.disconnect();
        }
    }

    private void install(File apk) {
        ApkProvider.setTargetFile(apk);
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            toast("请先允许本应用安装未知来源应用");
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                alert("无法打开设置", "请到系统设置里手动允许安装未知应用后重试。");
            }
            return;
        }
        Uri uri = Uri.parse("content://" + ApkProvider.AUTHORITY + "/" + apk.getName());
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            alert("无法启动安装器", "文件已下载到：\n" + apk.getAbsolutePath());
        }
    }

    /* ==================== 菜单 / 设置 ==================== */

    private void showMenu() {
        final String base = repoBase();
        String repoShow = (base == null) ? "未设置" : base;
        final String[] items = new String[]{
                "立即检查更新（当前 v" + versionName + "）",
                "设置更新仓库（" + repoShow + "）",
                "下载线路：切换下一线路（" + LINE_NAMES[lineIdx] + "）",
                "手动打开下载页",
                "关于"
        };
        new AlertDialog.Builder(this)
                .setTitle("一炮涨停")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            doCheck(true);
                        } else if (which == 1) {
                            askRepo();
                        } else if (which == 2) {
                            lineIdx = (lineIdx + 1) % LINE_NAMES.length;
                            sp.edit().putInt("line", lineIdx).apply();
                            toast("已切换到 " + LINE_NAMES[lineIdx]);
                        } else if (which == 3) {
                            if (base == null) {
                                askRepo();
                            } else {
                                openUrl("https://github.com/" + base + "/releases");
                            }
                        } else {
                            alert("关于",
                                    "一炮涨停 v" + versionName + "（build " + versionCode + "）\n\n"
                                            + "电视端 A 股 K 线看盘工具。\n"
                                            + "行情来自东方财富公开接口，仅供个人看盘参考。\n\n"
                                            + "更新源：" + repoShow + "\n"
                                            + "快捷键：菜单键 = 本菜单，U = 检查更新");
                        }
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void askRepo() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        et.setSingleLine(true);
        String cur = sp.getString("repo", "");
        et.setText(cur);
        et.setHint("例如 yourname/yipaozhangting");

        new AlertDialog.Builder(this)
                .setTitle("设置更新仓库")
                .setMessage("填 GitHub 仓库，两种写法都行：\n  yourname/yipaozhangting\n  https://github.com/yourname/yipaozhangting")
                .setView(et)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String v = et.getText().toString().trim();
                        sp.edit().putString("repo", v).apply();
                        if (repoBase() == null) {
                            alert("格式不对", "需要一个 owner/repo 形式的仓库地址。");
                        } else {
                            toast("已保存，开始检查更新");
                            doCheck(true);
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            alert("没有可用浏览器", url);
        }
    }

    /* ==================== 网络 ==================== */

    private JSONObject httpJson(String urlStr) {
        String body = httpGet(urlStr);
        if (body == null) return null;
        try {
            return new JSONObject(body);
        } catch (Exception e) {
            return null;
        }
    }

    private String httpGet(String urlStr) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(urlStr);
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(7000);
            c.setReadTimeout(9000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "YPZT-TV/" + versionName);
            if (c.getResponseCode() != 200) return null;
            InputStream in = new BufferedInputStream(c.getInputStream());
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /* ==================== 杂项 ==================== */

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void alert(String title, String msg) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton("知道了", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        try {
            if (web != null) {
                web.loadUrl("about:blank");
                web.destroy();
            }
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }
}
