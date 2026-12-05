# Fork 说明

- 上游：`https://github.com/Leisurelybear/TVKeyboard`
- 本仓库：`https://github.com/f1uke76/TVKeyboard`
- 分支：`feature/scan-ime`

保留 `upstream` remote，后续可以持续合并上游更新。

## 本分支改了什么

1. **输入法面板**
   - 不再显示任何按键键盘，不再显示大块文字预览。
   - 面板高度跟着卡片自适应（`wrap_content` 量出实际高度再定窗口高度），整条区域透明。
   - 一张小二维码卡片，下面一行状态：`扫码以输入` / `已连接`。
   - 应用界面保持原样，不被全屏透明层覆盖。
   - 卡片位置（贴左/贴右）与二维码尺寸（72~200dp，步进 8dp）可在主界面「二维码面板」里调，
     下次拉起输入法生效；偏好在 `PanelPrefs`（SharedPreferences `tvkb_panel`）。
   - 圆角同心对齐：卡片 12dp、白色底板 4dp、卡片内边距 8dp（内圆角 = 外圆角 − 内边距），
     白色底板用 `clipToOutline` 把二维码位图裁到圆角内。
   - 风格可切换：个性化设置里的「圆润 / 尖锐」，尖锐模式下卡片与白底都用直角 drawable
     且关掉 `clipToOutline`；偏好在 `PanelPrefs`（`qr_rounded`）。
   - 窗口不画任何自己的东西：背景透明、`setDimAmount(0)`、清掉 `FLAG_DIM_BEHIND`，
     并把输入视图的各级父容器背景置空 —— 否则输入法窗口顶部会漏出一条白边。

2. **手机网页**
   - 只剩一个输入框，没有任何按钮。
   - 输入框使用 `enterkeyhint="send"`，手机输入法右下角显示“发送”。
   - 发送后电视按输入框声明的 editor action 提交（NEXT/未指定降级为 DONE，
     避免 WiFi 密码框跳焦点），并收起输入法。

3. **组合输入同步**
   - WebSocket 文本消息新增 `composing` 字段。
   - 手机输入拼音时，电视输入框用 `setComposingText` 实时显示拼音。
   - 手机选字后，电视用 `finishComposingText` 提交最终中文，并与手机输入框保持一致。
   - 支持在已有文本后追加、退格、整段替换。

4. **连接稳定性**
   - 服务 token 持久化到 SharedPreferences，输入法进程重启后手机页面仍可用原 token 重连。
   - 输入框重新获得焦点时，会把框内已有文本同步给手机，避免首次输入重复。

5. **主界面**
   - 只保留「个性化设置」一张卡片：位置（贴左/贴右）、大小（72~200dp）、风格（圆润/尖锐），
     去掉了电视端/手机端入口和说明文字；按键文字居中，避免贴左被裁。

6. **调试接口**
   - 主界面“关于” → 连点版本号 5 次进入调试界面。
   - 调试界面显示输入法状态、连接数、地址、token、最后文本/动作和本地日志。
   - 也可以直接启动：
     `adb shell am start -n com.tvkeyboard/.DebugActivity`

7. **启动图标与 TV banner**
   - 源自 Gboard 官方矢量（`art/Gboard_logo.svg`，Wikimedia Commons 收录），不是手绘模仿。
   - 只保留蓝色键盘本体（底座 / 渐变 / 两排键帽 / 空格键，共 6 条官方 path），
     白色盾牌和盾牌里的彩色 G 全部移除。
   - 键盘按 0.8 整体缩放并居中，四周留白，不挤满画布。
   - `res/drawable/ic_keyboard.xml` 是上面这份 SVG 转成的 Android VectorDrawable；
     `res/mipmap-*/ic_launcher.png` 与 `res/drawable-*/banner.png` 由同一份矢量渲染，
     TV banner 在 `AndroidManifest.xml` 通过 `android:banner` 接入。

## 构建

环境：JDK 17、Android SDK 34、Gradle 8.7。

```bash
gradle -p . :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

## 安装到盒子

```bash
adb connect <盒子IP>:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell ime enable com.tvkeyboard/.tv.TvInputMethodService
adb shell ime set com.tvkeyboard/.tv.TvInputMethodService
```

## 合并上游

```bash
git fetch upstream
git checkout feature/scan-ime
git merge upstream/master
```

如果上游也改了 `TvInputMethodService`、`TvHttpServer`、手机网页或 WebSocket 协议，冲突一般集中在这几个文件；以本分支的 `composing` 字段和右下角面板为准。

## 已知边界

- 只对调用系统输入法的输入框有效。视频 App 自绘搜索框、强制自带输入法的界面无法接管。
- 二维码里的 token 是局域网访问凭证，不要把这个端口映射到公网。
- 当前版本号仍沿用上游 `1.0.4`，正式定版前不主动升版本。
