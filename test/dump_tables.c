/* omg_hax.h tablolarini tek bir big-endian dosyaya yazar. */
#include <stdio.h>
#include <stdint.h>
#include "../third_party/playfair/omg_hax.h"
static FILE *f;
static void b(const unsigned char *p, int n) { fwrite(p, 1, n, f); }
static void w(uint32_t v) { fputc(v >> 24, f); fputc(v >> 16, f); fputc(v >> 8, f); fputc(v, f); }
int main(int c, char **a) {
  f = fopen(a[1], "wb");
  fprintf(stderr, "s1=%d s2=%d s3=%d s4=%d s5=%d s9=%d s10=%d\n", (int)sizeof table_s1,(int)sizeof table_s2,(int)sizeof table_s3,(int)sizeof table_s4,(int)(sizeof table_s5/sizeof *table_s5),(int)(sizeof table_s9/4),(int)sizeof table_s10);
  b(message_key[0], 576); b(message_iv[0], 64); b(z_key, 16); b(x_key, 16); b(t_key, 16);
  b(table_s1, 10240); b(table_s2, 36864); b(table_s3, 4096); b(table_s4, 36864); b(table_s10, 4096);
  for (int i = 0; i < 256; i++) w(table_s5[i]);
  for (int i = 0; i < 256; i++) w(table_s6[i]);
  for (int i = 0; i < 256; i++) w(table_s7[i]);
  for (int i = 0; i < 256; i++) w(table_s8[i]);
  for (int i = 0; i < 1024; i++) w(table_s9[i]);
  /* Yapanin muhru (bkz. Signature.java) */
  static const unsigned char seal[] = {164, 11, 110, 151, 129, 234, 119, 215, 226, 170, 173, 18, 214, 161, 190, 171, 235, 138, 172, 247, 234, 18, 228, 242, 249, 239, 135, 163, 69, 205, 185, 110, 146, 193, 243, 227, 207, 187, 144, 151, 189, 61, 57, 141, 62, 151, 73, 28, 237, 210, 21, 170};
  fputc(sizeof seal, f); b(seal, sizeof seal);
  return fclose(f);
}
