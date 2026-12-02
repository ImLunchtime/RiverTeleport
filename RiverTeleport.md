# RiverTeleport
一个为Paper设计的TPA/Home/Warp传送插件，但是大部分功能使用Dialog菜单实现，对Geyser基岩版互通服务器更友好。（Geyser可以自动转译Dialog菜单为基岩版Form菜单）

支持Folia。要求服务器MC版本>=1.21.6。

不要在支持1.21.6-客户端的服务器中使用这个，这会严重降低低版本玩家的体验。

默认传送预热3秒，通过Title和Subtitle提示玩家。

配置文件分为`messages.yml`，`dialog.yml`和`config.yml`，分别负责消息文本，Dialog文本，所有功能配置。语言默认提供简体中文。

## 传送菜单

传送菜单使用Dialog实现，分为一个家菜单和一个TPA菜单。
```
/tpmt：打开TPA菜单（Dialog）
/tpmh：打开家菜单（Dialog）
```

TPA菜单首页是在线玩家列表，顶部有输入框可以直接输入玩家名称，输入后点击搜索按钮，插件会重新打开Dialog菜单，实现搜索玩家，下方则是一个列表的按钮，对应在线玩家。一级菜单底部有翻页按钮，一页最多20名玩家。
点击后进入二级菜单，二级菜单会显示这名玩家的用户名，并且包含申请TPA，申请TPAHere按钮和一个返回按钮。

Home菜单首页是玩家的家列表，列出玩家的所有家，不分页。点击一条记录后，进入详细信息界面（同样可通过`/edithome <home>`指令打开），可以选择操作：传送、编辑名称、删除。

## TPA

### TPA传送指令：

```
/tpa <player>：请求传送到玩家
/tpahere <player>：请求玩家传送到这里

/ta：接受传送
/tpaccept：接受传送
/td：拒绝传送
/tpadeny：拒绝传送
```

### TPA消息：

TPA，接收方：
```
[←] player请求传送到你的位置
点击按钮：[✓接受] [✕拒绝]
```
TPAhere，接收方：
```
[→] player请求你传送到他的位置
点击按钮：[✓接受] [✕拒绝]
```

### 基岩版TPA消息：

TPA，接收方：
```
[←] player请求传送到你的位置
/ta接受，/td拒绝
```
TPAhere，接收方：
```
[→] player请求你传送到他的位置
/ta接受，/td拒绝
```

## Home

Home（家）可以视作传送点，玩家设置一个家后可以随时传送回去。在配置文件中可以配置玩家能拥有多少个家，并且如果玩家有`riverteleport.bypasshomelimit`权限节点，可以绕过这个限制。

### Home指令：

```
/sethome [name]：设置一个家，名称不填写则默认为“家”
/home [name]：传送回家，名称不填写则默认为最新设置的家
/delhome <name>：删除一个家
/edithome <name>：编辑一个家（利用Dialog菜单）
/homes：家列表（Dialog，同Home菜单）
```

## Warp

Warp是公共的传送点，只有管理员可以设置，但是玩家可以随时传送到这些传送点。

### Warp指令：

```
/setwarp <name>：设置一个传送点
/warp <name>：传送到传送点
/delwarp <name>：删一个除传送点
```

## 插件权限：

```
riverteleport.bypasslimit：绕过家数量限制
riverteleport.bypasswarmup：绕过传送预热时间（如果预热时间没有在配置文件中禁用）
riverteleport.command.*：对应所有指令
riverteleport.admin.viewhomes：/homes [player]可查看其他玩家的家
riverteleport.admin.setwarp
riverteleport.admin.warp
riverteleport.admin.delwarp
```