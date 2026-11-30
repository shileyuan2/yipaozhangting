#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
一炮涨停 · 一键发布到 GitHub

前提：本目录就是要推送的仓库根目录（里面有 manifest.json 和 release/yipaozhangting.apk）

用法：
    export GH_TOKEN=你的token
    python3 发布.py --repo 你的用户名/yipaozhangting --create

    # 以后发新版：先换掉 release/yipaozhangting.apk，再
    python3 发布.py --repo 用户名/仓库 --bump patch --note "修复 30 分钟线不刷新"

参数：
    --repo     owner/repo
    --create   仓库不存在时自动创建（token 需要 repo 权限）
    --bump     patch / minor / major，自动给 versionCode+1、versionName 升位
    --note     本次更新说明（写进 manifest.json 的 changelog）
"""

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request

API = "https://api.github.com"
UPLOAD = "https://uploads.github.com"
APK_REL = "release/yipaozhangting.apk"


def die(msg):
    print("✗ " + msg)
    sys.exit(1)


def api(token, path, method="GET", data=None, raw_path=None):
    url = (raw_path or (API + path))
    body = None
    headers = {
        "Authorization": "token " + token,
        "Accept": "application/vnd.github+json",
        "User-Agent": "ypzt-release",
    }
    if data is not None:
        body = json.dumps(data).encode("utf-8")
        headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=45) as r:
            txt = r.read().decode("utf-8")
            return json.loads(txt) if txt.strip() else {}
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "ignore")[:400]
        die("GitHub 接口返回 %s：%s" % (e.code, detail))
    except Exception as e:
        die("网络异常：%s" % e)


def bump_versions(manifest, kind):
    vc = int(manifest.get("versionCode", 1)) + 1
    name = manifest.get("versionName", "1.0.0")
    parts = [int(x) for x in re.findall(r"\d+", name)[:3]]
    while len(parts) < 3:
        parts.append(0)
    if kind == "major":
        parts = [parts[0] + 1, 0, 0]
    elif kind == "minor":
        parts = [parts[0], parts[1] + 1, 0]
    else:
        parts = [parts[0], parts[1], parts[2] + 1]
    return vc, ".".join(str(p) for p in parts)


def run(cmd, cwd, quiet=True):
    r = subprocess.run(cmd, cwd=cwd, shell=False,
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    out = r.stdout.decode("utf-8", "ignore")
    if r.returncode != 0:
        die("命令失败：%s\n%s" % (" ".join(cmd), out[-600:]))
    if not quiet:
        print(out)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", required=True, help="owner/repo")
    ap.add_argument("--create", action="store_true")
    ap.add_argument("--bump", choices=["patch", "minor", "major"])
    ap.add_argument("--note", default="")
    ap.add_argument("--private", action="store_true")
    args = ap.parse_args()

    token = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN")
    if not token:
        die("请先设置环境变量 GH_TOKEN")

    root = os.path.dirname(os.path.abspath(__file__))
    mpath = os.path.join(root, "manifest.json")
    apk = os.path.join(root, APK_REL)
    if not os.path.isfile(mpath):
        die("找不到 manifest.json")
    if not os.path.isfile(apk):
        die("找不到 %s，请先放入编译好的 APK" % APK_REL)

    manifest = json.load(open(mpath, encoding="utf-8"))

    # 1) 升版本
    if args.bump:
        vc, vn = bump_versions(manifest, args.bump)
        manifest["versionCode"] = vc
        manifest["versionName"] = vn
        print("→ 版本升到 v%s (code %d)" % (vn, vc))

    # 2) 同步 APK 指纹
    blob = open(apk, "rb").read()
    manifest["size"] = len(blob)
    manifest["sha256"] = hashlib.sha256(blob).hexdigest()
    manifest["updated"] = __import__("datetime").date.today().isoformat()
    if args.note:
        manifest["changelog"] = args.note
    json.dump(manifest, open(mpath, "w", encoding="utf-8"),
              ensure_ascii=False, indent=2)
    print("→ manifest 已更新：v%s / %d 字节" % (manifest["versionName"], manifest["size"]))

    owner, repo = args.repo.split("/", 1)

    # 3) 仓库不存在则创建
    if args.create:
        me = api(token, "/user")
        print("→ 当前账号：%s" % me.get("login"))
        try:
            api(token, "/repos/%s/%s" % (owner, repo))
            print("→ 仓库已存在，直接使用")
        except SystemExit:
            api(token, "/user/repos", "POST", {
                "name": repo,
                "description": "一炮涨停 · 电视大屏 A 股 K 线看盘",
                "private": bool(args.private),
                "has_issues": True,
                "has_wiki": False,
                "auto_init": False,
            })
            print("→ 已创建仓库 %s/%s" % (owner, repo))

    # 4) 提交并推送
    git = ["git", "-c", "user.name=YPZT", "-c", "user.email=ypzt@local"]
    if not os.path.isdir(os.path.join(root, ".git")):
        run(["git", "init"], root)
        run(["git", "checkout", "-b", "main"], root)
    run(git + ["add", "-A"], root)
    run(git + ["commit", "-m", "release v%s" % manifest["versionName"]], root)
    url = "https://x-access-token:%s@github.com/%s/%s.git" % (token, owner, repo)
    try:
        run(["git", "remote", "set-url", "origin", url], root)
    except SystemExit:
        run(["git", "remote", "add", "origin", url], root)
    run(["git", "push", "-u", "origin", "main", "--force"], root)
    print("→ 代码与 APK 已推送到 %s" % args.repo)

    # 5) 建 Release（顺手把 APK 挂成 Release 资源）
    tag = "v" + manifest["versionName"]
    releases = api(token, "/repos/%s/%s/releases" % (owner, repo))
    exist = [r for r in releases if r.get("tag_name") == tag]
    if exist:
        rel = exist[0]
        print("→ Release %s 已存在，跳过创建" % tag)
    else:
        rel = api(token, "/repos/%s/%s/releases" % (owner, repo), "POST", {
            "tag_name": tag,
            "name": "一炮涨停 %s" % tag,
            "body": manifest.get("changelog", ""),
            "target_commitish": "main",
        })
        print("→ 已创建 Release %s" % tag)

    up = "%s/repos/%s/%s/releases/%s/assets?name=yipaozhangting.apk" % (
        UPLOAD, owner, repo, rel["id"])
    req = urllib.request.Request(up, data=blob, method="POST", headers={
        "Authorization": "token " + token,
        "Content-Type": "application/vnd.android.package-archive",
        "User-Agent": "ypzt-release",
    })
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            r.read()
        print("→ APK 已挂到 Release 资源")
    except urllib.error.HTTPError as e:
        print("  (Release 资源上传失败，不影响更新：App 走仓库内文件) %s" % e.code)

    print("\n完成。")
    print("  仓库      https://github.com/%s" % args.repo)
    print("  国内镜像  https://cdn.jsdelivr.net/gh/%s@main/manifest.json" % args.repo)
    print("  电视上按【菜单】键，把仓库填成 %s 即可自动收到更新。" % args.repo)


if __name__ == "__main__":
    main()
