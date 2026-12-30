/* Orijinal C kodundan test vektorleri uretir: mode'lu 164 bayt mesaj + 72 bayt anahtar -> 16 bayt */
#include <stdio.h>
#include <stdlib.h>
#include "../third_party/playfair/playfair.h"
static void hex(unsigned char *p, int n) { while (n--) printf("%02x", *p++); }
int main(void) {
  unsigned char m[164], c[72], k[16]; srand(12345);
  for (int t = 0; t < 4000; t++) {
    for (int i = 0; i < 164; i++) m[i] = rand() >> 4;
    for (int i = 0; i < 72; i++) c[i] = rand() >> 4;
    m[12] = t & 3; hex(m, 164); putchar(' '); hex(c, 72); putchar(' ');
    playfair_decrypt(m, c, k); hex(k, 16); putchar('\n');
  }
}
