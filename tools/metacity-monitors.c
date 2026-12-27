// Goes before the metacity of tools/hidden-display and no other program: its list of monitors has the last one twice.
// metacity 3.52 keeps the numbers of the monitors that a full screen window covers when one is unplugged, and lets a number that is one too large pass (`validate_fullscreen_monitors`,
// `monitor > n_monitor_infos`): it reads past the list, and the window is made as large as what lies there, 29799x24947 for one. muffin and mutter forget the numbers.
#define _GNU_SOURCE
#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>

typedef struct { int number; short x, y, width, height; } ScreenInfo;

ScreenInfo *XineramaQueryScreens(void *display, int *count) {
  ScreenInfo *all = ((ScreenInfo *(*)(void *, int *))dlsym(RTLD_NEXT, "XineramaQueryScreens"))(display, count);
  if (!all || *count == 0) return all;
  ScreenInfo *told = malloc((*count + 1) * sizeof *told);
  memcpy(told, all, *count * sizeof *told);
  told[*count] = all[*count - 1];
  told[*count].number = *count;
  free(all);
  *count += 1;
  return told;
}
