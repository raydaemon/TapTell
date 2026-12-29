# TapTell (点读乐园)

English | [简体中文](README.zh-CN.md)

An offline learning app for small children, built for a 1404×1872 Android 14 e-ink tablet:
black on white, no animations, paged grids instead of scrolling.

- **Picture cards** — numbers, animals, plants, fruits & vegetables, shapes, vehicles. Tap a picture
  to hear its name; a switch chooses Chinese (with pinyin) or English, never both at once. Numbers
  are drawn as something to count: the digit 5 over five apples. A "find it" mode asks for a
  picture by voice and the child taps it.
- **Nursery rhymes** — 30 public-domain tunes. Pictures matching the lyrics change every 5, 10 or 20
  seconds. Three modes: music only, Chinese lyrics read over the music, English lyrics read over
  the music.
- **Fables, fairy tales and myths** — 30 of each, retold in short sentences, with pinyin above every
  character, an English version, narration and automatic page turning.
- **Doodle board** — draw with a finger or the stylus: three pen widths, eraser, undo, clear.
- **Settings** — volume, speech speed (0.1× to 4×, slowed for toddlers by default), cards per page
  (2, 4, 8 or 12), line-art pictures and brightness. The settings button is on every page and opens after five quick
  taps, so a child does not wander into it.

Button icons are from [Lucide](https://lucide.dev) (ISC licence); `tools/lucide_icons.py` fetches
them and converts them to Android vector drawables.

Pictures are emoji. With "线条画" (line art) switched on in the settings they are drawn as pure
black line drawings from the bundled monochrome [Noto Emoji](https://fonts.google.com/noto/specimen/Noto+Emoji)
font (SIL Open Font License, `app/src/main/assets/fonts`), and the shapes as outlines; e-ink shows
these more crisply than colour emoji turned into greys.

The interface is in Chinese.

## Build

```
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Needs JDK 17+ and the Android SDK (`sdk.dir` in `local.properties`). The app has no dependencies
beyond the Android framework.

## Content and audio

All content is data in `app/src/main/assets`:

| File | What |
| --- | --- |
| `content.json` | picture categories, and songs (melody as a note string, lyric lines) |
| `stories.json` | stories, one object per page |
| `stories_py.json` | generated: pinyin for every character of every story page |
| `audio/` | generated: every spoken clip and song melody |

The device has no text-to-speech engine, so all speech is generated ahead of time and shipped in
the APK. After editing the JSON files run:

```
pip install numpy edge-tts pypinyin      # plus ffmpeg on the PATH
ONLY_NEW=1 python3 tools/gen_audio.py    # drop ONLY_NEW=1 to regenerate everything
```

Speech uses Microsoft Edge neural voices (the text is sent to Microsoft); `TTS=say` uses the
offline macOS voices instead. Song melodies are synthesised locally from the note strings.
Pinyin comes from pypinyin plus the correction rules in `tools/gen_audio.py`; check the output when
adding stories.

## Your own songs

Recordings can be added without rebuilding. Put a folder per song on the device:

```
/sdcard/Android/data/com.inkkids.app/files/songs/<song name>/
    one audio file   (mp3, m4a, ogg, wav, flac)
    any pictures     (jpg, png, webp; shown in file-name order)
```
