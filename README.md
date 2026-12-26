# JiuJiuItem · 啾啾分拣

基于 Programie 的 ItemSorter 1.7 和 master aaccdb1，遵循 MIT 许可。目标是 Folia 26.2 和 Java 25。插件端提供 SQLite 驱动，构建不需要上游私有 Maven 凭据。

## 使用

在箱子或木桶侧面放普通墙牌。投料牌第一行写 [投料箱]，储存牌第一行写 [储存箱]。两张牌由同一玩家设置，第二行填写相同的组名，第三行留空。往储存箱放一个样品，再往投料箱放同种物品。按物品类型识别目标，实际堆叠保留物品附加信息。

储存牌第四行可写 记忆,连箱,顺序:1。记忆让空箱继续接收原有种类，连箱查找六面相邻同类容器，顺序数字越小越优先。兼容 [ItemSource]、[ItemTarget]、p、mc、o:1。旧权限 itemsorter.create、itemsorter.persistent、itemsorter.destroyAny、itemsorter.command 保留。分组按账号 UUID 和名称隔离，不代替领地、锁箱插件的权限保护。

输入 /jjitem 帮助 查看说明。对准记忆牌使用 /jjitem 记忆 列表、/jjitem 记忆 添加 minecraft:iron_ingot、/jjitem 记忆 移除 minecraft:iron_ingot 或 /jjitem 记忆 清空。管理员可用 /jjitem 解绑 玩家 分组名 删除绑定，实体牌需手动拆除。/jjitem 自检 用临时背包验证搬运。兼容 /itemsorter persistent list|add|remove|clear 和 /itemsorter remove-signs。

Folia 只在同一区域内读写已加载的容器，跨区和跨世界均跳过，恢复可达后再尝试。空闲重试约 2 秒，未加载重试约 5 秒。配置以插件自带 config.yml 为准。数据保存在 plugins/JiuJiuItem/database.db，不会自动接管旧目录。迁移前停服并保留旧库，不要同时运行两版。

## 编译

JDK 25 下运行 gradlew.bat clean build，默认生成测试版。独立候选构建使用 gradlew.bat clean build -PpluginVersion=1.7.1。输出 build/libs/JiuJiuItem.jar。构建依赖 Gradle 9.7.1、PaperMC Maven 公共仓库和 Maven Central。保留上游版权及历史记录。
