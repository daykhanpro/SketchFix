# Google Colab-da işlet (mugt). Runtime -> Change runtime type -> GPU.
# Netije: quickdraw.tflite + labels.txt  -> assets/ papkasyna goý.
import os, urllib.request, urllib.parse
import numpy as np
from PIL import Image
import tensorflow as tf

CATS = ["airplane","alarm clock","ambulance","angel","ant","apple","arm","axe","backpack","banana",
 "basket","bat","bear","bed","bee","bicycle","bird","book","bread","bridge","bus","butterfly",
 "cactus","cake","camera","candle","car","cat","chair","circle","clock","cloud","computer","cow",
 "crab","crown","cup","diamond","dog","dolphin","door","dragon","duck","ear","elephant","envelope",
 "eye","face","fan","feather","fence","finger","fire hydrant","fish","flower","foot","fork","frog",
 "giraffe","guitar","hammer","hand","hat","headphones","horse","hospital","house","key","knife",
 "ladder","leaf","light bulb","lightning","lion","moon","mountain","mouse","mushroom","octopus",
 "pencil","pizza","rabbit","rainbow","sailboat","scissors","shoe","snake","spider","star","sun",
 "table","tree","truck","umbrella","whale"]

# Türkmençe atlar (ýok bolsa iňlisçe galýar; islän ady üýtgedip bilersiň)
TK = {"airplane":"uçar","alarm clock":"budilnik","ambulance":"tiz kömek","angel":"perişde","ant":"garynja",
 "apple":"alma","arm":"gol","axe":"palta","backpack":"ryukzak","banana":"banan","basket":"sebet",
 "bat":"ýarasa","bear":"aýy","bed":"krowat","bee":"arry","bicycle":"welosiped","bird":"guş","book":"kitap",
 "bread":"çörek","bridge":"köpri","bus":"awtobus","butterfly":"kebelek","cactus":"kaktus","cake":"tort",
 "camera":"kamera","candle":"şem","car":"awtoulag","cat":"pişik","chair":"oturgyç","circle":"tegelek",
 "clock":"sagat","cloud":"bulut","computer":"kompýuter","cow":"sygyr","crab":"ýengeç","crown":"täç",
 "cup":"käse","dog":"it","dolphin":"delfin","door":"gapy","duck":"ördek","ear":"gulak","elephant":"pil",
 "envelope":"konwert","eye":"göz","face":"ýüz","fish":"balyk","flower":"gül","foot":"aýak","fork":"çotga",
 "frog":"gurbaga","giraffe":"žiraf","guitar":"gitara","hammer":"çekiç","hand":"el","hat":"şlýapa",
 "horse":"at","house":"öý","key":"açar","knife":"pyçak","ladder":"basgançak","leaf":"ýaprak","lion":"ýolbars",
 "moon":"aý","mountain":"dag","mouse":"syçan","mushroom":"kömelek","pencil":"galam","pizza":"pisa",
 "rabbit":"towşan","rainbow":"alagöwher","scissors":"gaýçy","shoe":"aýakgap","snake":"ýylan","spider":"möý",
 "star":"ýyldyz","sun":"gün","table":"stol","tree":"agaç","truck":"ýük maşyny","umbrella":"jetir","whale":"kit"}

PER = 3000   # her kategoriýadan näçe surat (köp = takyk, ýöne ujypsyz haýal)
BASE = "https://storage.googleapis.com/quickdraw_dataset/full/numpy_bitmap/"

def norm(a):
    """28x28 suraty: çyzygyň töwereginden kes, 24 px-e sygdyr, merkezde goý (telefondaky bilen birmeňzeş)."""
    img = a.reshape(28, 28)
    ys, xs = np.where(img > 20)
    out = np.zeros((28, 28), np.float32)
    if len(xs) == 0: return out
    crop = img[ys.min():ys.max()+1, xs.min():xs.max()+1]
    h, w = crop.shape
    s = 24.0 / max(h, w)
    nh, nw = max(1, round(h*s)), max(1, round(w*s))
    r = np.asarray(Image.fromarray(crop).resize((nw, nh), Image.BILINEAR), np.float32) / 255.0
    oy, ox = (28-nh)//2, (28-nw)//2
    out[oy:oy+nh, ox:ox+nw] = r
    return out

X, Y = [], []
for i, c in enumerate(CATS):
    path = f"/tmp/{i}.npy"
    urllib.request.urlretrieve(BASE + urllib.parse.quote(c) + ".npy", path)
    arr = np.load(path)[:PER]
    X.extend(norm(a) for a in arr); Y.extend([i]*len(arr))
    os.remove(path)
    print(i+1, "/", len(CATS), c)
X = np.array(X, np.float32)[..., None]; Y = np.array(Y, np.int32)
idx = np.random.permutation(len(X)); X, Y = X[idx], Y[idx]

L = tf.keras.layers
m = tf.keras.Sequential([
    L.Input((28, 28, 1)),
    L.Conv2D(32, 3, padding="same", activation="relu"), L.MaxPool2D(),
    L.Conv2D(64, 3, padding="same", activation="relu"), L.MaxPool2D(),
    L.Conv2D(128, 3, padding="same", activation="relu"), L.MaxPool2D(),
    L.Flatten(), L.Dropout(0.3), L.Dense(256, activation="relu"), L.Dropout(0.3),
    L.Dense(len(CATS), activation="softmax")])
m.compile("adam", "sparse_categorical_crossentropy", metrics=["accuracy"])
m.fit(X, Y, epochs=12, batch_size=256, validation_split=0.05)

conv = tf.lite.TFLiteConverter.from_keras_model(m)
conv.optimizations = [tf.lite.Optimize.DEFAULT]
open("quickdraw.tflite", "wb").write(conv.convert())
open("labels.txt", "w", encoding="utf-8").write("\n".join(TK.get(c, c) for c in CATS))
print("Taýýar: quickdraw.tflite + labels.txt, size KB =", os.path.getsize("quickdraw.tflite")//1024)
try:
    from google.colab import files
    files.download("quickdraw.tflite"); files.download("labels.txt")
except Exception: pass
