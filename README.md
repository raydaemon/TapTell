# 点读乐园 (InkKids)

An offline learning app for small children, built for a 1404×1872 Android 14 e-ink tablet:
black on white, no animations, paged grids instead of scrolling.

- **识数 / 识图** — numbers, animals, plants, fruits & vegetables, shapes, vehicles. Tap a picture to
  hear its name; a switch chooses Chinese (with pinyin) or English. "找一找" mode asks for a picture
  and the child taps it.
- **儿歌** — 30 public-domain nursery rhymes. Pictures matching the lyrics change every 5, 10 or 20
  seconds. Three modes: music only, Chinese + music, English + music.
- **寓言 / 童话 / 神话** — 30 stories each, retold in short sentences, with per-character pinyin, an
  English version, narration and automatic page turning.
- A volume bar at the bottom of every page.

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
