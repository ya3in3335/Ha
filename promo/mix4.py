# Usage: python3 mix4.py out4/vo.mp3 out4/meta.json out.wav
# Sound effects for promo/ad4.html (cue sheet exported by `node render.mjs meta`), mixed under the voice-over. No music.
import json, numpy as np, subprocess, sys, wave
SR = 44100
meta = json.load(open(sys.argv[2])); DUR = meta['DURATION']; N = int(SR * DUR)
rng = np.random.default_rng(7)
def t_(d): return np.arange(int(SR * d)) / SR
def env(n, a=.005, r=.2):
    t = np.arange(n) / SR; return np.minimum(1, t / max(a, 1e-4)) * np.exp(-t / r)
def add(buf, x, at, g=1.0):
    i = int(at * SR); j = min(len(buf), i + len(x)); buf[i:j] += x[:j - i] * g
def lp(x, a):
    y = np.empty_like(x); s = 0.0
    for i, v in enumerate(x): s += a * (v - s); y[i] = s
    return y
def boom(): t = t_(1.2); f = 38 + 70 * np.exp(-t * 7); n = lp(rng.standard_normal(len(t)), .02); return (np.sin(2 * np.pi * np.cumsum(f) / SR) + .6 * n) * np.exp(-t * 3.2)
def whoosh(d=.45):
    n = rng.standard_normal(int(SR * d)); a = np.linspace(.02, .35, len(n)); y = np.empty_like(n); s = 0
    for i, v in enumerate(n): s += a[i] * (v - s); y[i] = s
    return y * np.sin(np.linspace(0, np.pi, len(n))) ** 2 * 1.6
def ding(f=1318.5):
    t = t_(.9); return (np.sin(2 * np.pi * f * t) + .45 * np.sin(2 * np.pi * f * 2.01 * t) + .2 * np.sin(2 * np.pi * f * 3 * t)) * env(len(t), .002, .22) * .5
def chime(): out = np.zeros(int(SR * 1.2)); [add(out, ding(f), i * .09, .8) for i, f in enumerate((1046.5, 1318.5, 1568, 2093))]; return out
def buzz():
    t = t_(.28); x = np.sign(np.sin(2 * np.pi * 110 * t)) * .5 + np.sign(np.sin(2 * np.pi * 116 * t)) * .5
    return lp(x, .25) * env(len(t), .003, .12) * .7
def pop(): t = t_(.12); f = 900 * np.exp(-t * 30) + 250; return np.sin(2 * np.pi * np.cumsum(f) / SR) * env(len(t), .001, .04) * .7
def tick(): t = t_(.03); return np.sin(2 * np.pi * 2400 * t) * env(len(t), .0005, .006) * .5
def blip(): t = t_(.25); f = np.where(t < .12, 660, 440); return np.sin(2 * np.pi * np.cumsum(f) / SR) * env(len(t), .002, .1) * .4
def horn():  # two short truck honks
    out = np.zeros(int(SR * .7))
    for at in (0, .3):
        t = t_(.22); x = sum(np.sign(np.sin(2 * np.pi * f * t)) for f in (330, 415)) * .5
        add(out, lp(x, .2) * np.minimum(1, np.minimum(t / .01, (.22 - t) / .03)), at, .6)
    return out
def ring():  # phone ringing, 2 bursts
    out = np.zeros(int(SR * 1.3))
    for at in (0, .6):
        t = t_(.45); x = np.sin(2 * np.pi * 1200 * t) * (np.sin(2 * np.pi * 20 * t) > 0)
        add(out, x * np.minimum(1, (.45 - t) / .03) * .35, at)
    return out
def down():  # falling tone (fuel draining)
    t = t_(.9); f = 700 * np.exp(-t * 2.2) + 120; return np.sin(2 * np.pi * np.cumsum(f) / SR) * env(len(t), .01, .5) * .45
FX = dict(boom=boom, whoosh=whoosh, ding=ding, chime=chime, buzz=buzz, pop=pop, tick=tick, blip=blip, horn=horn, ring=ring, down=down)

sfx = np.zeros(N)
for c in meta['SFX']: add(sfx, FX[c['type']](), c['at'], c['g'])
vo = np.frombuffer(subprocess.run(['ffmpeg', '-v', 'error', '-i', sys.argv[1], '-f', 's16le', '-ac', '1', '-ar', str(SR), '-'], capture_output=True).stdout, np.int16) / 32768
voice = np.zeros(N); add(voice, vo, 0.0)
mix = voice + sfx * .32
mix *= np.minimum(1, (DUR - np.arange(N) / SR) / .6)
mix = np.tanh(mix * 1.1) / np.tanh(1.1)
st = np.stack([mix, mix], 1)
with wave.open(sys.argv[3], 'wb') as w:
    w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes((np.clip(st, -1, 1) * 32767).astype(np.int16).tobytes())
print('ok', DUR, len(meta['SFX']))
