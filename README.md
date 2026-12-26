# CodeLock 1.5.2

PyCharm 逐字锁定插件。在缺失版中按键时，插件按锁定原文补字。未锁定文件保持正常输入。

[下载 CodeLock 1.5.2 安装包](https://github.com/xuan2464/CodeLock/raw/main/CodeLock-1.5.2.zip) · [保留的 1.5.1 版本](./CodeLock-1.5.1.zip)

## 安装与使用

在 PyCharm 中打开「设置 → 插件 → 齿轮 → 从磁盘安装插件」，选择下载的 ZIP 文件，无需解压。重启 PyCharm 后，在插件列表确认版本为 1.5.2。最低 IDE 构建号为 263。

- 中文输入法上屏的汉字直接触发补字，无需再走一遍插件的拼音选词。用英文按键补汉字时，仍保留插件的拼音预览和候选框。
- 取消中文组词或切回英文后可以继续按键。系统输入法还在组词时，可按 Esc 取消。
- 光标不在缺口时，按键会定位并补入下一个缺口。到文末后若前面仍有缺口，会回到第一个缺口。有选区时从选区起点寻找缺口，保留选中的文字。多光标输入只补一次。
- 已补完的锁定文件不会继续插入任意文字。若状态栏提示当前内容与原文不符，请结束组词或撤销额外修改。插件不会强行覆盖这些内容。

## 本次修复

旧版在系统输入法写入临时拼音后可能永久丢失缺口位置。1.5.2 会保留有效位置，在组词结束时检查文字是否恢复。撤销版本切换或重新关联文档时，插件优先核对已保存的缺口位置，只在剩余文字能与原文按序对应时重建位置。原版的磁盘保存保护及 1.5.1 的候选框清理逻辑继续生效。

## 构建和测试

仓库包含补丁源码和安装包。完整的原版源码未提供。构建以仓库内的 1.5.1 ZIP 为基础，使用 JDK 25、PowerShell 7 和本机 PyCharm 2026.3 的平台库。将下方路径换成本机安装路径。

~~~powershell
$ide = "$env:LOCALAPPDATA/Programs/PyCharm 2026.3.0.2"
./build.ps1 -IDE $ide
javac -encoding UTF-8 -cp build/CodeLock/lib/CodeLock.jar -d build/unit tests/GapCheck.java
java -cp "build/CodeLock/lib/CodeLock.jar;build/unit" local.codelock.GapCheck
./tests/run-ide.ps1 -IDE $ide
~~~

随机测试覆盖 10,000 组缺口、重复字符、Unicode 和输入法预编辑场景。集成测试在 build/ide-test 下使用独立的 PyCharm 配置和临时文档，通过编辑器的输入法事件和按键处理器验证中英文切换、撤销重做、跨缺口补字、保存保护和未锁定文件输入。测试未操作真实系统输入法的候选窗口。
