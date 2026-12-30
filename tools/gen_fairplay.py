# Aktarıcı · © 2026 Ege Ertekin · GPL-3.0
"""C dosyalarindaki sabitleri (cevap mesajlari, default_sap) Java'ya aktarir."""
import re
P='third_party/playfair/'
t=open(P+'fairplay_playfair.c',encoding='utf-8').read()
t=t[t.index('reply_message'):]; t=t[t.index('{{')+1:t.index('}}')+1]
rows=[bytes(int(x,16) for x in re.findall(r'0x([0-9a-f]+)',r)).hex() for r in t.split('},')]
assert [len(r) for r in rows]==[284]*4
open('src/tv/aktarici/FairPlayReplies.java','w',encoding='utf-8',newline='\n').write('''/* playfair ve UxPlay kodundan Java'ya aktarıldı (GPL-3.0, bkz. third_party/playfair).
 * Java aktarımı: Aktarıcı · © 2026 Ege Ertekin */
'''+'package tv.aktarici;\n\n/** Otomatik uretildi: tools/gen_fairplay.py */\nfinal class FairPlayReplies {\n    private FairPlayReplies() {}\n    static final String[] REPLY = {\n'+''.join(f'        "{r}",\n' for r in rows)+'    };\n}\n')
o=open(P+'omg_hax.c',encoding='utf-8').read(); s=o[o.index('unsigned char default_sap[]'):]
sap=bytes(int(x,16) for x in re.findall(r'0x([0-9a-fA-F]+)',s))
f='src/tv/aktarici/FairPlay.java'; j=open(f,encoding='utf-8').read()
j=j.replace('@SAP@',sap[0x80:0x100].hex())
# permute_block_1: hedef bayt -> tablo ofseti
b=o[o.index('void permute_block_1'):o.index('unsigned char* permute_table_2')]
tab=[None]*16
for d,off in re.findall(r'block\[(\d+)\] = table_s3\[(?:(0x[0-9a-f]+)\+)?',b): tab[int(d)]=int(off or '0',16)
print(len(sap),tab)
j=j.replace('static final int[] P1_TABLE = new int[16];','private static final int[] P1_TABLE = {'+', '.join(hex(x) for x in tab)+'};')
open(f,'w',encoding='utf-8',newline='\n').write(j)
