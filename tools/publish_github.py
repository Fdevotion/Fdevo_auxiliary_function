#!/usr/bin/env python3
"""把 FAF 工程发布到 GitHub（只依赖标准库，不需要 git / gh）。

用法（在工程根目录下）：
    set GITHUB_TOKEN=ghp_xxx
    python tools\\publish_github.py whoami
    python tools\\publish_github.py create --name fdevo-auxiliary-function --private
    python tools\\publish_github.py push --repo <owner>/<repo> --message "FAF 0.1.1"

设计说明：
- 用 Git Data API：先逐个文件建 blob，再一次建 tree、一次提交、最后更新 ref，
  所以整次发布会是**一个提交**，不会产生上百个"Create xxx"的噪声提交。
- 只发布 include() 里列出的文件：源码、构建脚本、README/LICENSE、截图、两个生成脚本、libs 里的依赖 jar。
  docs/refs（反编译参考 34MB）、run/、build/、.gh/、.gradle/ 一律不上传。
"""

from __future__ import annotations

import argparse
import base64
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

API = "https://api.github.com"
UA = "faf-publisher/1.0"

REPO_ROOT = Path(__file__).resolve().parent.parent

# 允许发布的前缀（目录）与单文件
INCLUDE_PREFIXES = (
    "src/",
    "gradle/wrapper/",
    "libs/",
    "docs/screenshots/",
    "docs/api/",
)
INCLUDE_FILES = (
    "build.gradle",
    "settings.gradle",
    "gradle.properties",
    "gradlew",
    "gradlew.bat",
    "README.md",
    "LICENSE",
    "COPYING",
    ".gitignore",
    "tools/make_icon.py",
    "tools/build_panorama.py",
    "tools/extract_video.py",
    "tools/capture_loading.py",
    "tools/publish_github.py",
)
# 即便命中前缀也排除
EXCLUDE_PARTS = (".gradle/", "build/", "run/", ".gh/", "docs/refs/", "docs/backup/")


def token() -> str:
    t = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    if not t:
        sys.exit("缺少 GITHUB_TOKEN 环境变量（GitHub 个人访问令牌）")
    return t.strip()


def request(method: str, path: str, payload: dict | None = None, tok: str | None = None,
            attempts: int = 5):
    url = path if path.startswith("http") else API + path
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    last = None
    for attempt in range(1, attempts + 1):
        req = urllib.request.Request(url, data=data, method=method)
        req.add_header("Authorization", f"Bearer {tok or token()}")
        req.add_header("Accept", "application/vnd.github+json")
        req.add_header("X-GitHub-Api-Version", "2022-11-28")
        req.add_header("User-Agent", UA)
        if data is not None:
            req.add_header("Content-Type", "application/json")
        try:
            with urllib.request.urlopen(req, timeout=120) as resp:
                body = resp.read()
                return json.loads(body) if body else {}
        except urllib.error.HTTPError as e:
            detail = e.read().decode("utf-8", "replace")
            if e.code in (500, 502, 503, 504) and attempt < attempts:
                last = f"HTTP {e.code}"
                time.sleep(2 * attempt)
                continue
            sys.exit(f"GitHub API {method} {url} -> HTTP {e.code}\n{detail}")
        except (urllib.error.URLError, OSError) as e:
            # 这台机器到 api.github.com 的 TLS 连接偶尔会被掐断，重试即可
            last = f"{type(e).__name__}: {getattr(e, 'reason', e)}"
            if attempt < attempts:
                print(f"  连接异常（{last}），第 {attempt} 次重试…")
                time.sleep(2 * attempt)
                continue
            sys.exit(f"连不上 GitHub：{last}")


def collect_files() -> list[Path]:
    picked: list[Path] = []
    for p in sorted(REPO_ROOT.rglob("*")):
        if not p.is_file():
            continue
        rel = p.relative_to(REPO_ROOT).as_posix()
        if any(part in rel for part in EXCLUDE_PARTS):
            continue
        if rel.startswith(INCLUDE_PREFIXES) or rel in INCLUDE_FILES:
            picked.append(p)
    return picked


def cmd_whoami(_args) -> None:
    user = request("GET", "/user")
    print(f"已认证：{user['login']}  ({user.get('name') or '-'})")
    print(f"仓库数：{user.get('public_repos')} public / {user.get('total_private_repos', 0)} private")


def cmd_create(args) -> None:
    user = request("GET", "/user")
    owner = user["login"]
    existing = None
    try:
        existing = request("GET", f"/repos/{owner}/{args.name}")
    except SystemExit:
        existing = None
    if existing and existing.get("full_name"):
        print(f"仓库已存在：{existing['full_name']}  -> {existing['html_url']}")
        return
    repo = request("POST", "/user/repos", {
        "name": args.name,
        "description": args.description,
        "private": bool(args.private),
        "has_issues": True,
        "has_wiki": False,
        "has_projects": False,
        "auto_init": False,
    })
    print(f"已创建仓库：{repo['full_name']}  private={repo['private']}")
    print(repo["html_url"])


def cmd_push(args) -> None:
    owner, _, name = args.repo.partition("/")
    if not name:
        sys.exit("--repo 要写成 owner/repo")
    files = collect_files()
    print(f"准备发布 {len(files)} 个文件到 {owner}/{name}（分支 {args.branch}）")

    parent_sha = None
    try:
        ref = request("GET", f"/repos/{owner}/{name}/git/ref/heads/{args.branch}")
        parent_sha = ref["object"]["sha"]
        print(f"分支 {args.branch} 已存在，将在 {parent_sha[:7]} 之上提交")
    except SystemExit:
        print(f"分支 {args.branch} 还不存在，创建首个提交")

    tree: list[dict] = []
    total = len(files)
    for i, path in enumerate(files, 1):
        rel = path.relative_to(REPO_ROOT).as_posix()
        content = path.read_bytes()
        blob = request("POST", f"/repos/{owner}/{name}/git/blobs", {
            "content": base64.b64encode(content).decode("ascii"),
            "encoding": "base64",
        })
        tree.append({"path": rel, "mode": "100644", "type": "blob", "sha": blob["sha"]})
        if i % 20 == 0 or i == total:
            print(f"  已上传 {i}/{total} 个文件…")

    tree_resp = request("POST", f"/repos/{owner}/{name}/git/trees", {"tree": tree})
    commit_payload = {
        "message": args.message,
        "tree": tree_resp["sha"],
        "parents": [parent_sha] if parent_sha else [],
    }
    commit = request("POST", f"/repos/{owner}/{name}/git/commits", commit_payload)
    print(f"提交已创建：{commit['sha'][:7]}  {args.message}")

    if parent_sha:
        request("PATCH", f"/repos/{owner}/{name}/git/refs/heads/{args.branch}", {
            "sha": commit["sha"],
            "force": False,
        })
    else:
        request("POST", f"/repos/{owner}/{name}/git/refs", {
            "ref": f"refs/heads/{args.branch}",
            "sha": commit["sha"],
        })

    # 顺手把默认分支指到这条分支，clone 下来就是它
    request("PATCH", f"/repos/{owner}/{name}", {"default_branch": args.branch})
    repo = request("GET", f"/repos/{owner}/{name}")
    print(f"完成：{repo['html_url']}  ({repo['default_branch']})")


def cmd_list(_args) -> None:
    files = collect_files()
    total = sum(f.stat().st_size for f in files)
    for f in files:
        print(f"  {f.relative_to(REPO_ROOT).as_posix()}  ({f.stat().st_size} B)")
    print(f"合计 {len(files)} 个文件，{total / 1024 / 1024:.2f} MB")


def upload_asset(owner: str, name: str, release_id: int, jar: Path) -> str:
    """把 jar 作为 release 附件上传（不经过 JSON，直接二进制 PUT）。"""
    url = f"https://uploads.github.com/repos/{owner}/{name}/releases/{release_id}/assets?name={urllib.parse.quote(jar.name)}"
    data = jar.read_bytes()
    req = urllib.request.Request(url, data=data, method="POST")
    req.add_header("Authorization", f"Bearer {token()}")
    req.add_header("Accept", "application/vnd.github+json")
    req.add_header("User-Agent", UA)
    req.add_header("Content-Type", "application/java-archive")
    req.add_header("Content-Length", str(len(data)))
    try:
        with urllib.request.urlopen(req, timeout=600) as resp:
            return json.loads(resp.read())["browser_download_url"]
    except urllib.error.HTTPError as e:
        sys.exit(f"上传附件失败 HTTP {e.code}\n{e.read().decode('utf-8', 'replace')[:800]}")


def cmd_release(args) -> None:
    owner, _, name = args.repo.partition("/")
    jar = (REPO_ROOT / args.jar).resolve()
    if not jar.is_file():
        sys.exit(f"找不到要发布的 jar：{jar}")
    body = args.notes or f"FAF {args.tag}\n\n见 README。"
    rel = request("POST", f"/repos/{owner}/{name}/releases", {
        "tag_name": args.tag,
        "name": args.title or f"FAF {args.tag}",
        "body": body,
        "draft": False,
        "prerelease": bool(args.prerelease),
    })
    print(f"Release 已创建：{rel['html_url']}")
    url = upload_asset(owner, name, rel["id"], jar)
    print(f"jar 已上传：{url}")


def main() -> None:
    ap = argparse.ArgumentParser(description="发布 FAF 工程到 GitHub")
    sub = ap.add_subparsers(dest="cmd", required=True)

    sub.add_parser("whoami", help="看看令牌属于谁").set_defaults(func=cmd_whoami)
    sub.add_parser("list", help="只看会发布哪些文件").set_defaults(func=cmd_list)

    c = sub.add_parser("create", help="创建仓库")
    c.add_argument("--name", required=True)
    c.add_argument("--description", default="Minecraft 26.3 / Fabric 辅助功能模组（Fdevo auxiliary function）")
    c.add_argument("--private", action="store_true")
    c.set_defaults(func=cmd_create)

    p = sub.add_parser("push", help="把工程推上去（单次提交）")
    p.add_argument("--repo", required=True, help="owner/repo")
    p.add_argument("--branch", default="main")
    p.add_argument("--message", default="Publish FAF")
    p.set_defaults(func=cmd_push)

    r = sub.add_parser("release", help="建 Release 并上传 jar")
    r.add_argument("--repo", required=True, help="owner/repo")
    r.add_argument("--tag", required=True, help="例如 v0.1.1")
    r.add_argument("--title", default=None)
    r.add_argument("--notes", default=None)
    r.add_argument("--jar", default="build/libs/Fdevo_auxiliary_function-0.1.1.jar")
    r.add_argument("--prerelease", action="store_true")
    r.set_defaults(func=cmd_release)

    args = ap.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
