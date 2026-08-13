# 常见问题 FAQ

## 任务相关

**Q：任务目标显示「未配置」？**
- 检查 `data/task/*.yml` 里 `config.configuration` 是否正确填写
- 格式随 `taskType` 不同（见 [任务编写指南](任务编写指南.md) 第三节）
- 改完执行 `/tz r`
- 若仍异常，确认 jar 已停服重启过（运行期换 jar 会加载异常）

**Q：任务奖励显示「无」？**
- 确认 `taskReward` 下 `money` / `playerpoints` / `exp` / `itemStacks` / `commands` 至少有一项有值
- 金币需装 Vault，点券需装 PlayerPoints，未安装则对应项跳过
- OP 因通配权限会命中 `tz.vip` 等权限组奖励（见下条）

**Q：VIP 奖励为啥 OP 也拿到了 / 显示和别人不一样？**
- 权限组奖励按权限节点匹配，`tz.vip` 这类带点的 key 是 Bukkit 路径
- OP 拥有 `tz.*` 通配权限，会命中最高权限组，属正常表现
- 想让 OP 不拿 VIP 奖励，就别给 OP 配 `tz.vip`（或对应节点）

**Q：物品提交任务交不上去？**
- 背包里要有 `config.configuration` 指定的原版物品与数量
- 输入 `/tz s` 提交（或在面板详情点「提交物品」按钮）

**Q：重置任务命令怎么用？**
- 玩家自己：`/tz rs`（完整 `/tztask reset`）
- 管理员重置某人全部：`/tz rs <玩家>`
- 管理员重置某任务：`/tz rs <玩家> <任务名>`
- 面板左下角红色 BARRIER 按钮也可重置当前周期

## 界面相关

**Q：物品 / 实体名是英文？**
- 显示依赖 `item-type.yml` / `entity-type.yml` 中文映射
- 缺映射的物品原样显示英文 ID，去对应文件补一行 `英文ID: 中文名` 再 `/tz r` 即可
- 任务 yml 写 `铁锭: 64` 或 `IRON_INGOT: 64` 都行，显示均为中文

**Q：龙核界面白屏 / 打不开？**
- 龙核界面需要**玩家客户端也装龙核 mod**
- 未装 mod 时把 `config.yml` 的 `dragoncore.enabled` 设为 `false` 用原生界面（默认即 false）

**Q：计分板顶掉了我原来的计分板？**
- `scoreboard.enabled` 默认已是 `false`，不抢占原计分板
- 若开启，插件会接管右侧栏；需要保留原计分板请保持 `false`

## 部署相关

**Q：运行期换 jar 报 NoClassDefFoundError？**
- 运行中替换 jar 会导致类加载错乱
- 解决：**停服 → 替换 jar → 再启动**

**Q：插件不加载 / 报错？**
- 确认 MC 版本为 1.12.2、服务端 Java 8
- 查看 `plugins/XTZ/logs/` 下的报错日志

**Q：任务不刷新 / 跨天没重置？**
- 每日任务每 60 秒检测本地日期，跨 0 点自动为在线玩家刷新
- 离线玩家下次上线时分配

## 更新相关

**Q：自动更新不生效？**
- 确认各服 `config.yml` 的 `updater.check-url` 已填且正确
- 确认 `publish.ps1` 的 `$Owner` / `$Repo` 正确，Release 已创建
- 更新必须**重启服务器**才生效
- 国内慢可加 `ghproxy.com` 镜像前缀（见 [自动更新](自动更新.md)）

**Q：控制台提示下载失败？**
- 检查网络与 `check-url` 是否可访问
- 临时开 `updater.debug: true` 打印详细错误
