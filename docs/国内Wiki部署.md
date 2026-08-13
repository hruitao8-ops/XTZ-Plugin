# 国内 Wiki 部署（Gitee Pages）

本项目根目录已经准备好静态 Wiki：`index.html`、`wiki.css`、`wiki.js` 会直接读取 `docs/` 下的中文手册。部署到 Gitee Pages 后，用户无需打开 GitHub 即可查看操作说明。

## 一、上传项目

建议把当前 XTZ 项目同步到一个 Gitee 仓库，例如 `XTZ-Plugin`。仓库必须包含：

```text
index.html
wiki.css
wiki.js
docs/
  README.md
  安装部署.md
  命令大全.md
  配置文件详解.md
  任务编写指南.md
  自动更新.md
  常见问题FAQ.md
```

> 不要上传 `target/`、`build-backups/`、测试服目录、玩家数据或任何 Token。

## 二、开启 Gitee Pages

1. 打开 Gitee 仓库首页。
2. 进入 **服务 → Gitee Pages**。
3. 选择分支：`main`。
4. 选择部署目录：`/`（根目录）。
5. 点击 **启动** / **部署**。
6. 等待构建完成，复制页面给出的访问地址。

常见地址形态：

```text
https://你的Gitee用户名.gitee.io/仓库名/
```

首次部署后若看到旧内容，等待几十秒再强制刷新浏览器（`Ctrl + F5`）。

## 三、每次更新 Wiki

只需修改 `docs/*.md` 或 Wiki 文件后，提交并推送到 Gitee：

```bash
git add .
git commit -m "docs: 更新 XTZ Wiki"
git push
```

回到 Gitee Pages 页面点一次 **更新** / **重新部署**，新版文档即可上线。

## 四、与 GitHub 自动更新的关系

Gitee Pages **只负责中文 Wiki**，不参与插件 jar 自动更新。

插件自动更新仍使用当前配置的 `latest.json`：

```text
https://ghproxy.net/https://raw.githubusercontent.com/hruitao8-ops/XTZ-Plugin/main/latest.json
```

因此即使 Wiki 放在 Gitee，XTZ 的 Release、自动检查、下载到 `update/`、重启替换 jar 的流程都不变。

## 五、建议在 Wiki 首页放的链接

部署完成后，可在 `README.md` 中补充你的实际 Gitee Pages 地址：

```markdown
- 国内操作手册：https://你的Gitee用户名.gitee.io/XTZ-Plugin/
```

如果后续购买新的国内服务器或绑定域名，也可以把这套静态文件直接迁移过去，不必重写文档。
