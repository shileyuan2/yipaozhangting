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
import java.io.FileInputStream;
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
            "国内加速 · gh-proxy",
            "GitHub 直连 · Release",
            "国内备用 · ghfast",
            "国内镜像 · jsDelivr"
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

    private long lastBack = 0L;

    private void jsCall(final String js) {
        try {
            web.evaluateJavascript(js, null);
        } catch (Exception ignored) {
        }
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
            /* 返回键：单击交给页面（关浮层/光标归位），2 秒内连按两次退出 */
            if (code == KeyEvent.KEYCODE_BACK) {
                if (e.getRepeatCount() >= 2) {          /* 长按返回 = 缩小 */
                    jsCall("window.__tvZoom&&window.__tvZoom(-1)");
                    return true;
                }
                if (e.getRepeatCount() == 0) {
                    jsCall("window.__tvKey&&window.__tvKey(27)");
                    long now = System.currentTimeMillis();
                    if (now - lastBack < 2000) {
                        finish();
                    } else {
                        lastBack = now;
                        toast("再按一次【返回】退出");
                    }
                }
                return true;
            }
            /* 长按 OK = 放大 K 线 */
            if ((code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER)
                    && e.getRepeatCount() >= 1) {
                jsCall("window.__tvZoom&&window.__tvZoom(1)");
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
        public void saveList(String json) {
            try {
                sp.edit().putString("list_json", json).apply();
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public String loadList() {
            try {
                return sp.getString("list_json", "");
            } catch (Exception e) {
                return "";
            }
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
        String v = sp.getString("repo", "shileyuan2/yipaozhangting");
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
                "https://gh-proxy.com/https://github.com/" + base + "/releases/latest/download/manifest.json?t=" + ts,
                "https://github.com/" + base + "/releases/latest/download/manifest.json?t=" + ts,
                "https://ghfast.top/https://raw.githubusercontent.com/" + base + "/main/manifest.json?t=" + ts,
                "https://cdn.jsdelivr.net/gh/" + base + "@main/manifest.json?t=" + ts
        };
    }

    private String[] apkUrls(String base) {
        String ts = String.valueOf(System.currentTimeMillis());
        String[] all = new String[]{
                "https://gh-proxy.com/https://github.com/" + base + "/releases/latest/download/" + APK_NAME + "?t=" + ts,
                "https://github.com/" + base + "/releases/latest/download/" + APK_NAME + "?t=" + ts,
                "https://ghfast.top/https://raw.githubusercontent.com/" + base + "/main/release/" + APK_NAME + "?t=" + ts,
                "https://cdn.jsdelivr.net/gh/" + base + "@main/release/" + APK_NAME + "?t=" + ts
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
                int bestVc = -1;
                String[] urls = manifestUrls(base);
                for (int i = 0; i < urls.length; i++) {
                    JSONObject o = httpJson(urls[i]);
                    if (o != null) {
                        int v = o.optInt("versionCode", 0);
                        if (v > bestVc) {
                            bestVc = v;
                            found = o;
                        }
                        if (v > versionCode) break;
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
                            pendingSha = info.optString("sha256", "");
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

    private String pendingSha = "";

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
                    if (downloadOne(urls[i], out, pd) && shaMatch(out)) {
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

    private boolean shaMatch(File f) {
        if (pendingSha == null || pendingSha.length() == 0) return true;
        FileInputStream in = null;
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            in = new FileInputStream(f);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString().equalsIgnoreCase(pendingSha.trim());
        } catch (Exception e) {
            return true;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
        }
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
                "分时图 / K线 切换",
                "下一个周期（日→周→月→分钟）",
                "输入代码 加入自选",
                "删除当前自选股",
                "当前股 置顶",
                "当前股 置底",
                "K线放大",
                "K线缩小",
                "K线缩放复位",
                "多股同屏（1 → 4 → 6 格）",
                "备份自选股到文件",
                "从备份恢复自选股",
                "检查更新（当前 v" + versionName + "）",
                "下载线路：切换下一线路（" + LINE_NAMES[lineIdx] + "）",
                "设置更新仓库（" + repoShow + "）",
                "添加指数（上证/深成/创业板/科创50…）",
                "退出应用"
        };
        new AlertDialog.Builder(this)
                .setTitle("一炮涨停")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            jsCall("window.__tvToggleTrend&&window.__tvToggleTrend()");
                        } else if (which == 1) {
                            jsCall("window.__tvNextPeriod&&window.__tvNextPeriod()");
                        } else if (which == 2) {
                            jsCall("window.__tvOpenPad&&window.__tvOpenPad()");
                        } else if (which == 3) {
                            askDelete();
                        } else if (which == 4) {
                            jsCall("window.__tvMoveTop&&window.__tvMoveTop()");
                        } else if (which == 5) {
                            jsCall("window.__tvMoveBottom&&window.__tvMoveBottom()");
                        } else if (which == 6) {
                            jsCall("window.__tvZoom&&window.__tvZoom(1)");
                        } else if (which == 7) {
                            jsCall("window.__tvZoom&&window.__tvZoom(-1)");
                        } else if (which == 8) {
                            jsCall("window.__tvZoomReset&&window.__tvZoomReset()");
                        } else if (which == 9) {
                            jsCall("window.__tvGrid&&window.__tvGrid()");
                        } else if (which == 10) {
                            exportList();
                        } else if (which == 11) {
                            importList();
                        } else if (which == 12) {
                            doCheck(true);
                        } else if (which == 13) {
                            lineIdx = (lineIdx + 1) % LINE_NAMES.length;
                            sp.edit().putInt("line", lineIdx).apply();
                            toast("已切换到 " + LINE_NAMES[lineIdx]);
                        } else if (which == 14) {
                            askRepo();
                        } else if (which == 15) {
                            askIndex();
                        } else if (which == 16) {
                            finish();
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

    private java.io.File backupFile() {
        java.io.File dir = getExternalFilesDir(null);
        if (dir == null) dir = getFilesDir();
        return new java.io.File(dir, "一炮涨停_自选股备份.json");
    }

    private void exportList() {
        jsCall("window.__tvDumpList&&window.__tvDumpList()");
    }

    private void afterExport(String json) {
        final String data = json;
        new Thread(new Runnable() {
            public void run() {
                String msg;
                try {
                    java.io.File f = backupFile();
                    if (f.getParentFile() != null) f.getParentFile().mkdirs();
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                    fo.write(data.getBytes("UTF-8"));
                    fo.close();
                    msg = "已备份 " + data.length() + " 字节\n\n" + f.getAbsolutePath();
                } catch (Exception e) {
                    msg = "备份失败：" + e.getMessage();
                }
                final String m = msg;
                ui.post(new Runnable() {
                    public void run() {
                        alert("自选股备份", m);
                    }
                });
            }
        }).start();
    }

    private void importList() {
        new Thread(new Runnable() {
            public void run() {
                String json = null;
                try {
                    java.io.File f = backupFile();
                    if (f.exists()) {
                        byte[] buf = new byte[(int) f.length()];
                        java.io.FileInputStream in = new java.io.FileInputStream(f);
                        int n = in.read(buf);
                        in.close();
                        json = new String(buf, 0, n, "UTF-8");
                    }
                } catch (Exception ignored) {
                }
                final String data = json;
                ui.post(new Runnable() {
                    public void run() {
                        if (data == null) {
                            alert("没有备份文件", "先点「备份自选股到文件」生成一份。\n\n" + backupFile().getAbsolutePath());
                        } else {
                            jsCall("window.__tvApplyList&&window.__tvApplyList(" + jsStr(data) + ")");
                            toast("已从备份恢复自选股");
                        }
                    }
                });
            }
        }).start();
    }

    private String jsStr(String s) {
        StringBuilder sb = new StringBuilder("'");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' || c == '\'') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else sb.append(c);
        }
        return sb.append("'").toString();
    }

    private void askIndex() {
        final String[][] IDX = {
                {"1.000001", "000001", "上证指数"},
                {"0.399001", "399001", "深证成指"},
                {"0.399006", "399006", "创业板指"},
                {"1.000688", "000688", "科创50"},
                {"1.000300", "000300", "沪深300"},
                {"1.000905", "000905", "中证500"},
                {"1.000016", "000016", "上证50"},
                {"0.899050", "899050", "北证50"}
        };
        String[] names = new String[IDX.length];
        for (int i = 0; i < IDX.length; i++) names[i] = IDX[i][2] + "（" + IDX[i][1] + "）";
        new AlertDialog.Builder(this)
                .setTitle("添加指数到自选")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String[] it = IDX[which];
                        jsCall("window.__tvAddIndex&&window.__tvAddIndex('" + it[0] + "','" + it[1] + "','" + it[2] + "')");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void askDelete() {
        new AlertDialog.Builder(this)
                .setTitle("删除当前自选股")
                .setMessage("确定把当前这只从自选股里删掉吗？\n（共 36 只内置，可随时用「输入代码」加回来）")
                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        jsCall("window.__tvDeleteCurrent&&window.__tvDeleteCurrent()");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void askRepo() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        et.setSingleLine(true);
        String cur = sp.getString("repo", "shileyuan2/yipaozhangting");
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
