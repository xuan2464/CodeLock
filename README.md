# CodeLock 1.5.1

PyCharm 逐字锁定插件。此修复版在刷新拼音时移除旧候选框，同一窗口只保留一个候选框。

## 安装

下载 [CodeLock-1.5.1.zip](./CodeLock-1.5.1.zip)，无需解压。在 PyCharm 的「设置 → 插件 → 齿轮 → 从磁盘安装插件」中选择该文件，重启后生效。插件声明最低 IDE 构建号为 263。

## 补丁

SingleBar.java 负责清理重复候选框。Patch.java 使用 JDK 25 修改原版 1.5.0 的 Composition.class 和插件版本号。仓库仅包含补丁源码和修复版安装包，完整插件源码未提供。

Swing 模拟测试已通过 500 次刷新。仍需在 PyCharm 中验证连续输入中文、滚动编辑器及取消选词时的显示效果。
