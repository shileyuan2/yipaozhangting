# 一炮涨停

电视大屏 A 股 K 线看盘 App。遥控器操作，行情来自东方财富公开接口，自带 GitHub / 国内镜像双线路自动更新。

![版本](https://img.shields.io/badge/version-1.0.2-red)

## 下载安装

直接下载 `release/yipaozhangting.apk` 装到电视或机顶盒即可（Android 5.0 及以上）。

国内加速下载：

- jsDelivr：`https://cdn.jsdelivr.net/gh/你的用户名/一炮涨停@main/release/yipaozhangting.apk`
- ghfast：`https://ghfast.top/https://raw.githubusercontent.com/你的用户名/一炮涨停/main/release/yipaozhangting.apk`

## 功能

- 日 / 周 / 月 / 60 分 / 30 分 / 15 分 / 5 分 七种周期
- 主图 K 线 + MA5/10/20/60，副图成交量 + MACD
- 十字光标回看，顶部同步显示开高低收量
- 内置 36 只成长赛道自选股（标注板块，龙头带 🐲），数字键输代码可加自选
- 遥控器全键支持，行情 20 秒自动刷新

## 遥控器操作

| 按键 | 作用 |
|---|---|
| ↑ ↓ | 切换自选股 |
| ← → | 十字光标左右移动 |
| OK / 确认 | 切换周期 |
| PgUp / PgDn | 放大 / 缩小 K 线数量 |
| 数字键 | 输入 6 位代码加入自选 |
| 返回 / Esc | 光标归位最新 |
| **菜单键** | 打开设置（检查更新 / 设置更新仓库 / 换线路） |
| U | 直接检查更新 |

## 更新机制

App 启动 4 秒后会自动检查一次，也可以在菜单里手动检查。

读取本仓库根目录的 `manifest.json`，比对 `versionCode`，有新版就弹窗提示，点「立即更新」自动下载并拉起系统安装器。

四条线路按顺序自动尝试，并在弹窗里提供「换线路」按钮一键切换：

| 线路 | 地址 |
|---|---|
| 国内加速 · ghfast | `ghfast.top/https://raw.githubusercontent.com/...` |
| GitHub 直连 | `raw.githubusercontent.com/...` |
| GitHub Release | `github.com/{owner}/{repo}/releases/latest/download/...` |

首次安装后按【菜单】键，把仓库填成你自己的 `用户名/仓库名` 即可。

## 发新版

```bash
# 1. 用 android/ 里的源码重新编译，把产物覆盖到 release/yipaozhangting.apk
# 2. 一键发布（自动升版本、push、建 Release）
export GH_TOKEN=你的token
python3 发布.py --repo 用户名/仓库 --bump patch --note "本次改了什么"
```

电视端下次检查就会看到新版本。

## 源码结构

```
manifest.json          更新清单（App 读这个）
release/               编译好的 APK
web/index.html         网页层（图表/交互），直接内嵌进 APK 的 assets
android/               安卓工程（无 Gradle，aapt2 + javac + d8 直接编）
发布.py                一键发布脚本
```

## 说明

行情数据来自东方财富公开接口，仅供个人看盘参考，不构成投资建议。本 App 不含交易功能。

## 更新线路（v1.0.2 起）

| 顺序 | 线路 | URL 形态 |
|---|---|---|
| 1 | 国内加速 · gh-proxy | `https://gh-proxy.com/https://github.com/shileyuan2/yipaozhangting/releases/latest/download/...` |
| 2 | GitHub 直连 · Release | `https://github.com/shileyuan2/yipaozhangting/releases/latest/download/...` |
| 3 | 国内备用 · ghfast | `https://ghfast.top/https://raw.githubusercontent.com/.../main/...` |
| 4 | 国内镜像 · jsDelivr | `https://cdn.jsdelivr.net/gh/shileyuan2/yipaozhangting@main/...` |

说明：1、2 走 Release 资产，不存在 CDN 缓存滞后；3、4 为兜底，可能滞后数小时。
App 会遍历全部线路取最大 versionCode，并对下载包做 SHA-256 校验，不符自动换下一条。
