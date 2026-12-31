# 点读乐园 (TapTell)

[English](README.md) | 简体中文

给幼儿用的离线点读应用，为 1404×1872 的 Android 14 墨水屏平板设计：白底黑字、没有动画、用翻页代替滚动。

- **识数 / 识图**：数字、动物、植物、水果蔬菜、形状、交通工具。点图片读出名字；用开关选择中文（带拼音）或英文，不混读。数字画成可以数的样子：数字 5 下面是五个苹果。「找一找」模式用语音提问，让孩子点出对应的图片。
- **儿歌**：37 首公版旋律。与歌词对应的图片每 5、10 或 20 秒切换一次。三种模式：纯音乐、中文+音乐、英文+音乐。
- **寓言 / 童话 / 神话**：各 30 篇，改写成短句，逐字注音，有英文版、朗读和自动翻页。
- **涂鸦板**：用手指或手写笔画画，三种笔粗细，有橡皮、撤销和清空。
- **设置**：音量、语速（0.1–4 倍，默认为幼儿放慢）、每页卡片数（2、4、8 或 12）、线条画和亮度。每页右上角都有设置按钮，要连按 5 下才打开，防止孩子误触。

按钮图标来自 [Lucide](https://lucide.dev)（ISC 许可）；`tools/lucide_icons.py` 负责下载并转换成 Android 矢量图。

图片都是 emoji。在设置里打开「线条画」后，改用内置的单色 [Noto Emoji](https://fonts.google.com/noto/specimen/Noto+Emoji) 字体（SIL 开源字体许可，在 `app/src/main/assets/fonts`）画成纯黑的线条画，形状也只画轮廓；墨水屏上比彩色 emoji 变成的灰色更清晰。

## 构建

```
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

需要 JDK 17 以上和 Android SDK（在 `local.properties` 里写 `sdk.dir`）。除 Android 框架外没有其他依赖。

## 内容和语音

所有内容都是 `app/src/main/assets` 下的数据文件：

| 文件 | 内容 |
| --- | --- |
| `content.json` | 图片分类，以及儿歌（用音符串写的旋律、歌词） |
| `stories.json` | 故事，每页一个对象 |
| `stories_py.json` | 自动生成：每页故事逐字的拼音 |
| `audio/` | 自动生成：全部语音和儿歌旋律 |

设备上没有语音合成引擎，所以语音都是提前生成好打包进 APK 的。修改 JSON 后运行：

```
pip install numpy edge-tts pypinyin      # 另需 ffmpeg
ONLY_NEW=1 python3 tools/gen_audio.py    # 去掉 ONLY_NEW=1 则全部重新生成
```

语音使用微软 Edge 神经网络音色（文本会发送给微软）；`TTS=say` 改用 macOS 自带的离线语音。儿歌旋律在本地按音符串合成。拼音由 pypinyin 加 `tools/gen_audio.py` 里的校正规则生成，新增故事后请检查一遍。

## 添加自己的儿歌

不用重新构建，在设备上为每首歌建一个文件夹即可：

```
/sdcard/Android/data/com.inkkids.app/files/songs/<歌名>/
    一个音频文件    (mp3, m4a, ogg, wav, flac)
    若干图片        (jpg, png, webp；按文件名顺序显示)
```
