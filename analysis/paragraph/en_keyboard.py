# İngilizce paragraf metninin denetimi (backend PhysicalKeyboard ve TurkishQKeyboard ile aynı geometri ve eşikler).
# Kullanım: python en_keyboard.py en metin.txt  |  python en_keyboard.py tr metin.txt
# Çıktı: harf çifti sayısı, kategori sayıları, uzak oranı, en az 4 kez geçen karakterler ve sık çiftler.
# Sıradan İngilizce (komite metni) %19 uzak; TEXT_EN %29, her kategoride ≥ 15 çift.
import math, re, sys
from collections import Counter
NEAR_MAX, FAR_MIN = 1.5, 5.0
def build(rows, left):
    keys={}
    for y,(off,ks,fs) in enumerate(rows):
        for i,(c,f) in enumerate(zip(ks,fs)):
            keys[c]=(off+i,y,'L' if c in left else 'R',f)
    return keys
# Fiziksel düzen (ISO/ANSI ortak harf geometrisi), karakterler ABD Q düzeninde
EN = build([(0.0,"1234567890-=","SRMIIIIMRSSS"),(0.5,"qwertyuiop[]","SRMIIIIMRSSS"),
            (0.75,"asdfghjkl;'","SRMIIIIMRSS"),(1.25,"zxcvbnm,./","SRMIIIIMRS")], "12345qwertasdfgzxcvb")
TR = build([(0.0,"1234567890*-","SRMIIIIMRSSS"),(0.5,"qwertyuıopğü","SRMIIIIMRSSS"),
            (0.75,"asdfghjklşi,","SRMIIIIMRSSS"),(0.25,"<zxcvbnmöç.","SSRMIIIIMRS")], "12345qwertasdfg<zxcvb")
TRL=set("çğıöşü")
def classify(kb,a,b,turkish=False):
    if a not in kb or b not in kb or not a.isalpha() or not b.isalpha(): return set()
    A,B=kb[a],kb[b]; cl=set()
    if a!=b:
        d=math.hypot(A[0]-B[0],A[1]-B[1]); cl.add('NEAR' if d<=NEAR_MAX else 'FAR' if d>=FAR_MIN else 'MID')
        if A[2]==B[2] and A[3]==B[3]: cl.add('SAME_FINGER')
    cl.add('SAME_HAND' if A[2]==B[2] else 'HAND_SWITCH')
    if turkish and (a in TRL or b in TRL): cl.add('TURKISH')
    return cl
def stats(text, kb, turkish=False):
    c=Counter(); pairs=0
    for a,b in zip(text,text[1:]):
        cl=classify(kb,a,b,turkish)
        if cl: pairs+=1; c.update(cl)
    return pairs,c
if __name__=='__main__':
    lang=sys.argv[1]; text=open(sys.argv[2]).read().strip()
    kb=EN if lang=='en' else TR
    pairs,c=stats(text,kb,lang=='tr')
    print(len(text),'chars',pairs,'letter pairs', dict(c), 'far%%=%.0f'%(100*c['FAR']/pairs))
    letters=Counter(ch for ch in text if ch.isalpha() or ch==' ')
    print('chars>=4:', ''.join(sorted(k for k,v in letters.items() if v>=4)))
    dg=Counter(a+b for a,b in zip(text,text[1:]) if a.isalpha() and b.isalpha())
    print('top digraphs', dg.most_common(16))
