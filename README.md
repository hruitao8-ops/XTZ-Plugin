# XTZ 循环任务插件

免费开源的 Minecraft 循环任务插件，支持日 / 周 / 月任务、YAML 配置、原生 GUI 与可选龙核界面。

- **适用核心**：Spigot / Paper 1.12.2
- **运行环境**：Java 8
- **主命令**：`/tztask`（别名：`/tz`、`/task`）
- **最新发布**：[GitHub Releases](https://github.com/hruitao8-ops/XTZ-Plugin/releases)
- **完整文档**：[docs/README.md](docs/README.md)
- **国内 Wiki**：已提供 Gitee Pages 静态站文件，部署步骤见 [docs/国内Wiki部署.md](docs/国内Wiki部署.md)

## 功能速览

- 循环任务：每日 / 每周 / 每月自动刷新
- YAML 任务文件：支持简短 `#` 注释，改完可用 `/tz r` 热重载
- 任务类型：提交物品、击杀实体、击杀 MythicMobs、在线时长等
- 奖励类型：控制台命令、Vault 金币、PlayerPoints 点券、权限组差异奖励
- 中文显示：物品、实体、在线时长等可由 `item-type.yml` / `entity-type.yml` 映射
- GUI：原生任务面板、任务完成后保留并显示“已完成”、支持重置按钮
- 龙核：DragonCore 为可选软依赖，默认关闭并使用原生 GUI
- 自动更新：GitHub Releases + `latest.json`，各服下载后重启自动替换 jar

## 快速开始

1. 从 [Releases](https://github.com/hruitao8-ops/XTZ-Plugin/releases) 下载 `XTZ-*.jar`，放入服务端 `plugins/`。
2. 启动服务器，插件会生成 `plugins/XTZ/` 的配置与示例任务。
3. 玩家输入 `/tz` 打开任务面板；管理员输入 `/tz h` 查看命令。
4. 修改 `plugins/XTZ/data/task/*.yml` 或配置后，执行 `/tz r` 热重载。

> 代码、任务与配置均为独立实现；项目以 [MIT License](LICENSE) 开源。

## 文档导航

| 文档 | 内容 |
|---|---|
| [安装部署](docs/安装部署.md) | 安装、依赖与数据目录 |
| [命令大全](docs/命令大全.md) | 玩家与管理员命令、短别名 |
| [配置文件详解](docs/配置文件详解.md) | 主配置、GUI、消息与中文映射 |
| [任务编写指南](docs/任务编写指南.md) | YAML 任务、奖励与权限组奖励 |
| [自动更新](docs/自动更新.md) | 发布新版与服务器更新接入 |
| [常见问题 FAQ](docs/常见问题FAQ.md) | 高频故障与排查方法 |
