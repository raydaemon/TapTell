#!/usr/bin/env python3
"""Generate every audio asset of InkKids from app/src/main/assets/content.json.

  - word clips (Chinese + English), quiz prompts and song lyric lines, spoken by Microsoft Edge neural voices (`pip install edge-tts`, needs network; the text is
    sent to Microsoft). TTS=say uses the offline macOS voices instead.
  - story narration (Chinese + English) and stories_py.json, the per-character pinyin of every
    story page (needs `pip install pypinyin`)
  - nursery rhyme melodies, synthesised from the note strings in content.json

Needs ffmpeg and numpy. Run again after editing content.json:

    python3 tools/gen_audio.py            # everything
    python3 tools/gen_audio.py songs      # only melodies
    python3 tools/gen_audio.py speech     # only spoken clips
    python3 tools/gen_audio.py stories    # only story narration + pinyin
    python3 tools/gen_audio.py pinyin     # only stories_py.json
    ONLY_NEW=1 python3 tools/gen_audio.py # skip spoken clips that already exist
"""
import json
import os
import subprocess
import sys
import tempfile
import time
import wave
from concurrent.futures import ThreadPoolExecutor

import numpy as np

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets")
AUDIO = os.path.join(ASSETS, "audio")
ENGINE = os.environ.get("TTS", "edge")  # "edge" or "say"
ZH_VOICE = os.environ.get("ZH_VOICE", "zh-CN-XiaoxiaoNeural" if ENGINE == "edge" else "Tingting")
EN_VOICE = os.environ.get("EN_VOICE", "en-US-AvaNeural" if ENGINE == "edge" else "Samantha")

FX = {
    "zh": {"right1": "答对了，你真棒！", "right2": "太棒了！", "right3": "真聪明！", "wrong": "不对哦，再试一试。"},
    "en": {"right1": "Great job!", "right2": "Well done!", "right3": "You got it!", "wrong": "Not quite. Try again."},
}


# Cuts the silence before and after speech (never inside it), then leaves a short breath at the end,
# The threshold is low and 60 ms are kept on each side: soft consonants ("s", "f", "h") at the edge
# of a word are barely louder than silence, and a word that loses them sounds clipped.
# so that clips played back to back ("小狗", "Dog") follow each other briskly.
TRIM = ("silenceremove=start_periods=1:start_threshold=-60dB:start_silence=0.06,areverse,"
        "silenceremove=start_periods=1:start_threshold=-60dB:start_silence=0.06,areverse,apad=pad_dur=0.2")


def encode(src, dst, rate, bitrate, trim=False):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    subprocess.run(
        ["ffmpeg", "-y", "-loglevel", "error", "-i", src, *(["-af", TRIM] if trim else []), "-ac", "1", "-ar", str(rate),
         "-c:a", "aac", "-b:a", bitrate, dst],
        check=True,
    )


def tts(job):
    voice, rate, text, rel = job
    if os.environ.get("ONLY_NEW") and os.path.exists(os.path.join(AUDIO, rel)):
        return rel  # ONLY_NEW=1: keep clips that already exist (their text has not changed)
    with tempfile.TemporaryDirectory() as tmp:
        if ENGINE == "say":
            raw = os.path.join(tmp, "a.aiff")
            subprocess.run(["say", "-v", voice, "-r", str(rate), "-o", raw, text], check=True)
        else:
            # `rate` is in words per minute for `say`; the neural voices only need slowing a little.
            raw = os.path.join(tmp, "a.mp3")
            slow = "-20%" if rate <= 150 else "-10%"
            cmd = [sys.executable, "-m", "edge_tts", "--voice", voice, f"--rate={slow}", "--text", text, "--write-media", raw]
            for attempt in range(4):  # the service drops a connection now and then
                done = subprocess.run(cmd, capture_output=True, text=True)
                if done.returncode == 0 and os.path.getsize(raw) > 0:
                    break
                time.sleep(2 * (attempt + 1))
            else:
                raise RuntimeError(f"edge-tts failed for {rel}: {done.stderr[-300:]}")
        encode(raw, os.path.join(AUDIO, rel), 24000, "48k", trim=True)
    return rel


def speech_jobs(content):
    jobs = []
    for cat in content["categories"]:
        for it in cat["items"]:
            i, zh, en = it["id"], it["zh"], it["en"]
            jobs.append((ZH_VOICE, 150, zh, f"zh/{i}.m4a"))
            jobs.append((EN_VOICE, 140, en, f"en/{i}.m4a"))
            jobs.append((ZH_VOICE, 160, f"找一找，{zh}在哪里？", f"find_zh/{i}.m4a"))
            jobs.append((EN_VOICE, 150, f"Find the {en.lower()}.", f"find_en/{i}.m4a"))
    for song in content["songs"]:
        for n, scene in enumerate(song["scenes"]):
            jobs.append((ZH_VOICE, 150, scene["t"], f"lyric_zh/{song['id']}_{n}.m4a"))
            jobs.append((EN_VOICE, 150, scene["en"], f"lyric_en/{song['id']}_{n}.m4a"))
    for lang, voice in (("zh", ZH_VOICE), ("en", EN_VOICE)):
        for name, text in FX[lang].items():
            jobs.append((voice, 160, text, f"fx_{lang}/{name}.m4a"))
    return jobs


def story_jobs(stories):
    jobs = []
    for s in stories:
        for n, page in enumerate(s["pages"]):
            jobs.append((ZH_VOICE, 145, page["zh"], f"story_zh/{s['id']}_{n}.m4a"))
            jobs.append((EN_VOICE, 145, page["en"], f"story_en/{s['id']}_{n}.m4a"))
    return jobs


# pypinyin reads characters in their dictionary tone. These phrases need the spoken reading instead:
# neutral tones, the particles 得/地, and a few characters with two readings.
PINYIN_FIXES = {
    "狐狸": "hú li", "葡萄": "pú tao", "耳朵": "ěr duo", "嘴巴": "zuǐ ba", "时候": "shí hou",
    "砖头": "zhuān tou", "姑娘": "gū niang", "奶奶": "nǎi nai", "爷爷": "yé ye", "妈妈": "mā ma",
    "妻子": "qī zi", "名字": "míng zi", "月亮": "yuè liang", "太阳": "tài yang", "地方": "dì fang",
    "告诉": "gào su", "喝干": "hē gān", "三只": "sān zhī", "都倒了": "dōu dǎo le", "不着": "bù zháo",
    "辛苦地": "xīn kǔ de", "一块地盖": "yī kuài de gài", "又长的": "yòu cháng de", "种了": "zhòng le",
    "吹不倒": "chuī bù dǎo", "相会": "xiāng huì", "还锤": "huán chuí", "数羊": "shǔ yáng", "零地响": "líng de xiǎng",
    "箭地射": "jiàn de shè", "呼地飞": "hū de fēi", "爬得": "pá de", "跑得": "pǎo de", "长得": "zhǎng de",
}
# Everyday words whose last syllable is spoken in the neutral tone.
NEUTRAL = (
    "朋友 you|东西 xi|知道 dao|喜欢 huan|漂亮 liang|聪明 ming|眼睛 jing|尾巴 ba|先生 sheng|太太 tai|婆婆 po|"
    "爸爸 ba|哥哥 ge|弟弟 di|姐姐 jie|妹妹 mei|宝宝 bao|星星 xing|衣服 fu|消息 xi|故事 shi|明白 bai|"
    "清楚 chu|舒服 fu|力气 qi|客气 qi|脾气 qi|认识 shi|休息 xi|商量 liang|事情 qing|师傅 fu|徒弟 di|"
    "骆驼 tuo|馒头 tou|里头 tou|外头 tou|石头 tou|木头 tou|骨头 tou|斧头 tou|舌头 tou|枕头 tou|"
    "公公 gong|叔叔 shu|娃娃 wa|头发 fa|窗户 hu|屁股 gu|脑袋 dai|口袋 dai|胳膊 bo|指甲 jia|"
    "蘑菇 gu|玫瑰 gui|萝卜 bo|豆腐 fu|苍蝇 ying|蛤蟆 ma|喇叭 ba|篱笆 ba|笑话 hua|热闹 nao|"
    "便宜 yi|厉害 hai|干净 jing|暖和 huo|凉快 kuai|结实 shi|老实 shi|糊涂 tu|麻烦 fan|困难 nan|"
    "答应 ying|打听 ting|收拾 shi|咳嗽 sou|吩咐 fu|照顾 gu|招呼 hu|称呼 hu|主意 yi|意思 si|"
    "功夫 fu|工夫 fu|大夫 fu|丈夫 fu|裁缝 feng|国王 wáng"
)
# A neutral-tone reading only replaces the last syllable, so the list above needs no first syllables.
NEUTRAL_LAST = dict(item.split(" ") for item in NEUTRAL.split("|") if not item.endswith("wáng"))
ADVERB_BEFORE_DE = (
    "高兴 开心 快乐 伤心 生气 得意 不停 飞快 辛苦 认真 勇敢 骄傲 着急 小心 奇怪 大声 小声 用力 努力 安静 仔细 "
    "耐心 惊讶 难过 拼命 很快 不断 突然 急忙 匆忙 好奇 害怕 温柔 热情 礼貌 客气 平安 顺利 幸福 自由 舒服 "
    "洋洋 眯眯 嘻嘻 呵呵 哈哈 汪汪 得意洋洋 兴奋 惊喜 吃惊 乖乖 狠狠 紧紧 牢牢 稳稳 远远 高高 轻轻 悄悄 慢慢 "
    "静静 默默 偷偷 好好 渐渐 深深 重重 一下 一起 飞一样 不解 疑惑 感激 惭愧 后悔 委屈 诚实 老实 "
    "神气 威风 大方 痛快 愉快 欢快 轻快 迅速 很慢 亲切 温和 严肃 坚定 悲伤 无奈 神秘 意外 "
    "一步一步 一天一天 一口一口 一颗一颗 一下一下 一针一针 一个一个 一点一点 一次一次 一遍一遍"
).split()


def particle_readings(text, syllables):
    """得 / 着 / 地 / 干 are read as particles far more often than pypinyin's dictionary tone suggests."""
    for i, ch in enumerate(text):
        before, after = text[i - 1:i], text[i + 1:i + 2]
        if ch == "得":
            strong = after in ("到", "意", "救", "胜") or before in ("", "，", "。", "也", "都", "就", "才", "又", "获", "取", "赢", "难")
            syllables[i] = "dé" if strong else "de"
        elif ch == "着":
            syllables[i] = "zháo" if before in ("睡", "不", "找", "猜") or after in ("急", "火", "凉") else "zhe"
        elif ch == "地" and (any(text[:i].endswith(a) for a in ADVERB_BEFORE_DE) or (i >= 2 and text[i - 1] == text[i - 2])):
            syllables[i] = "de"
        elif ch == "干":
            dry = before in tuple("喝晒吹擦烤晾烘风弄饼") or after in tuple("净草燥粮巴枯")
            syllables[i] = "gān" if dry else "gàn"  # dry / to do
        elif ch == "背" and after in tuple("走你着它他她起回过"):
            syllables[i] = "bēi"  # to carry on the back
        elif ch == "种" and (after in tuple("了田麦地树花菜瓜豆") or before == "己"):
            syllables[i] = "zhòng"  # to plant; "zhǒng" is a kind or a seed
        elif ch == "教" and after not in tuple("室堂育训师") and before not in tuple("请求领指管家"):
            syllables[i] = "jiāo"  # to teach someone something
        elif ch == "倒" and (before in "砍吹推摔跌病打绊撞" or after in ("在", "下")):
            syllables[i] = "dǎo"  # to fall over; "dào" is to pour or to reverse
        elif ch == "长" and ((before == "又" and after == "又") or before in ("变", "长") or after == "长"):
            syllables[i] = "cháng"  # long; "zhǎng" is to grow
        elif ch == "只" and before and before in "一两三四五六七八九十几这那有每" and after not in "好能有是要够看穿剩留在把会想":
            syllables[i] = "zhī"  # the measure word, not "only"
    for word, last in NEUTRAL_LAST.items():
        at = text.find(word)
        while at >= 0:
            syllables[at + len(word) - 1] = last
            at = text.find(word, at + 1)


TONE_MARKS = {1: "āēīōūǖ", 2: "áéíóúǘ", 3: "ǎěǐǒǔǚ", 4: "àèìòùǜ"}


def tone_of(syllable):
    for tone, marks in TONE_MARKS.items():
        if any(ch in marks for ch in syllable):
            return tone
    return 0


def fix_pinyin(text, syllables):
    """Particles and neutral tones, PINYIN_FIXES, then the tone changes of 一 and 不 as school books print them."""
    particle_readings(text, syllables)
    for phrase, reading in PINYIN_FIXES.items():
        at = text.find(phrase)
        while at >= 0:
            syllables[at:at + len(phrase)] = reading.split()
            at = text.find(phrase, at + 1)
    for i, ch in enumerate(text[:-1]):
        following = tone_of(syllables[i + 1])
        if ch == "一" and following:
            syllables[i] = "yí" if following == 4 else "yì"
        elif ch == "不" and following:
            syllables[i] = "bú" if following == 4 else "bù"
    return syllables


def story_pinyin(stories):
    """{story id: [per page: one syllable per character, "" for punctuation]}"""
    from pypinyin import Style, pinyin

    out = {}
    for s in stories:
        pages = []
        for page in s["pages"]:
            text = page["zh"]
            syllables = [p[0] for p in pinyin(text, style=Style.TONE, errors=lambda run: [""] * len(run))]
            assert len(syllables) == len(text), (text, syllables)
            pages.append(fix_pinyin(text, syllables))
        out[s["id"]] = pages
    return out


SEMITONE = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
SR = 44100
BASE = 523.25  # the octave of "C" in the note strings (C5: a bright music-box register)


def parse_notes(text):
    """'C D:0.5 G,:2 C' R | ...' -> [(freq or None, beats)]. ',' = octave down, ''' = octave up."""
    out = []
    for tok in text.split():
        if tok == "|":
            continue
        name, _, dur = tok.partition(":")
        beats = float(dur) if dur else 1.0
        if name == "R":
            out.append((None, beats))
            continue
        semi = SEMITONE[name[0]]
        for ch in name[1:]:
            semi += {"#": 1, "b": -1, ",": -12, "'": 12}[ch]
        out.append((BASE * 2 ** (semi / 12), beats))
    return out


def tone(freq, seconds):
    ring = seconds + 0.35  # let the note ring a little into the next one
    t = np.arange(int(ring * SR)) / SR
    wave_ = sum(a * np.sin(2 * np.pi * freq * k * t) for k, a in ((1, 1.0), (2, 0.35), (3, 0.12), (4, 0.05)))
    env = np.minimum(1.0, t / 0.008) * np.exp(-2.6 * t)
    tail = int(0.05 * SR)
    env[-tail:] *= np.linspace(1, 0, tail)
    return wave_ * env


def render_song(song):
    spb = 60.0 / song["bpm"]
    notes = parse_notes(song["notes"])
    verse = sum(b for _, b in notes) * spb
    gap = 2 * spb
    repeats = 2
    buf = np.zeros(int((repeats * (verse + gap) + 1) * SR))
    pos = 0.0
    for _ in range(repeats):
        for freq, beats in notes:
            if freq is not None:
                w = tone(freq, beats * spb)
                start = int(pos * SR)
                buf[start:start + len(w)] += w
            pos += beats * spb
        pos += gap
    buf = buf[: int(pos * SR)]
    buf = 0.85 * buf / np.max(np.abs(buf))
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, "s.wav")
        with wave.open(wav, "wb") as f:
            f.setnchannels(1)
            f.setsampwidth(2)
            f.setframerate(SR)
            f.writeframes((buf * 32767).astype("<i2").tobytes())
        encode(wav, os.path.join(AUDIO, "songs", song["id"] + ".m4a"), SR, "96k")
    return song["id"], pos


def main():
    what = sys.argv[1] if len(sys.argv) > 1 else "all"
    with open(os.path.join(ASSETS, "content.json"), encoding="utf-8") as f:
        content = json.load(f)
    if what in ("all", "songs"):
        for song in content["songs"]:
            sid, secs = render_song(song)
            print(f"song {sid}: {secs:.1f}s")
    if what in ("all", "speech"):
        jobs = speech_jobs(content)
        with ThreadPoolExecutor(6) as pool:
            done = list(pool.map(tts, jobs))
        print(f"speech clips: {len(done)}")
    if what in ("all", "stories", "pinyin"):
        with open(os.path.join(ASSETS, "stories.json"), encoding="utf-8") as f:
            stories = json.load(f)["stories"]
        with open(os.path.join(ASSETS, "stories_py.json"), "w", encoding="utf-8") as f:
            json.dump(story_pinyin(stories), f, ensure_ascii=False)
    if what in ("all", "stories"):
        with ThreadPoolExecutor(4) as pool:
            done = list(pool.map(tts, story_jobs(stories)))
        print(f"story clips: {len(done)}")


if __name__ == "__main__":
    main()
