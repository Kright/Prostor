// A stand-in for libXrandr.so.2 in front of the real one, for tests alone: it tells GLFW of each monitor of the server, as `xrandr --setmonitor` makes them, as if an output with a
// screen on it were there. An Xvfb has one output, however many monitors it is cut into, and GLFW counts outputs. tools/hidden-display builds it and puts it in the way.
#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>

typedef unsigned long ID;

typedef struct { ID id; unsigned width, height; unsigned long dotClock; unsigned hSyncStart, hSyncEnd, hTotal, hSkew, vSyncStart, vSyncEnd, vTotal; char *name; unsigned nameLength;
  unsigned long modeFlags; } ModeInfo;
typedef struct { unsigned long timestamp, configTimestamp; int ncrtc; ID *crtcs; int noutput; ID *outputs; int nmode; ModeInfo *modes; } ScreenResources;
typedef struct { unsigned long timestamp; ID crtc; char *name; int nameLen; unsigned long mm_width, mm_height; unsigned short connection, subpixel_order; int ncrtc; ID *crtcs; int nclone;
  ID *clones; int nmode, npreferred; ID *modes; } OutputInfo;
typedef struct { unsigned long timestamp; int x, y; unsigned width, height; ID mode; unsigned short rotation; int noutput; ID *outputs; unsigned short rotations; int npossible;
  ID *possible; } CrtcInfo;
typedef struct { ID name; int primary, automatic, noutput, x, y, width, height, mwidth, mheight; ID *outputs; } MonitorInfo;

extern char *XGetAtomName(void *display, ID atom);

static void *real(const char *name) {
  static void *library;
  if (!library) library = dlopen(REAL, RTLD_NOW | RTLD_LOCAL);
  void *found = library ? dlsym(library, name) : NULL;
  if (!found) abort();
  return found;
}

#define PASS(name) void *name(void *a, void *b, void *c, void *d, void *e) { return ((void *(*)(void *, void *, void *, void *, void *))real(#name))(a, b, c, d, e); }
PASS(XRRQueryExtension) PASS(XRRQueryVersion) PASS(XRRSelectInput) PASS(XRRUpdateConfiguration)

// ids of outputs, crtcs and modes are all made of the name of a monitor, an atom, which stays while others come and go
static ID root;
static const ID made = 0x10000000;

static MonitorInfo *monitors(void *display, int *count) { return ((MonitorInfo *(*)(void *, ID, int, int *))real("XRRGetMonitors"))(display, root, 1, count); }

static int find(void *display, ID id, MonitorInfo *into) {
  int count;
  MonitorInfo *all = monitors(display, &count);
  int found = 0;
  for (int i = 0; i < count; i++) if (all[i].name + made == id) { *into = all[i]; found = 1; }
  if (all) free(all);
  return found;
}

ScreenResources *XRRGetScreenResourcesCurrent(void *display, ID window) {
  root = window;
  int count;
  MonitorInfo *all = monitors(display, &count);
  ScreenResources *told = calloc(1, sizeof *told);
  told->ncrtc = told->noutput = told->nmode = count;
  told->outputs = told->crtcs = calloc(count + 1, sizeof(ID));
  told->modes = calloc(count + 1, sizeof(ModeInfo));
  for (int i = 0; i < count; i++) {
    told->outputs[i] = all[i].name + made;
    told->modes[i] = (ModeInfo){ .id = all[i].name + made, .width = all[i].width, .height = all[i].height, .dotClock = 60000000, .hTotal = 1000, .vTotal = 1000 };
  }
  if (all) free(all);
  return told;
}

void XRRFreeScreenResources(ScreenResources *told) { free(told->outputs); free(told->modes); free(told); }

OutputInfo *XRRGetOutputInfo(void *display, ScreenResources *resources, ID output) {
  OutputInfo *told = calloc(1, sizeof *told);
  MonitorInfo monitor;
  told->connection = 1;
  told->name = strdup("");
  if (!find(display, output, &monitor)) return told;
  char *name = XGetAtomName(display, monitor.name);
  free(told->name);
  *told = (OutputInfo){ .crtc = output, .name = name, .nameLen = strlen(name), .mm_width = monitor.mwidth, .mm_height = monitor.mheight, .ncrtc = 1, .nmode = 1 };
  told->crtcs = told->modes = calloc(1, sizeof(ID));
  told->modes[0] = output;
  return told;
}

void XRRFreeOutputInfo(OutputInfo *told) { free(told->name); free(told->modes); free(told); }

CrtcInfo *XRRGetCrtcInfo(void *display, ScreenResources *resources, ID crtc) {
  CrtcInfo *told = calloc(1, sizeof *told);
  MonitorInfo monitor;
  if (find(display, crtc, &monitor)) *told = (CrtcInfo){ .x = monitor.x, .y = monitor.y, .width = monitor.width, .height = monitor.height, .mode = crtc, .rotation = 1 };
  return told;
}

void XRRFreeCrtcInfo(CrtcInfo *told) { free(told); }

ID XRRGetOutputPrimary(void *display, ID window) {
  root = window;
  int count;
  MonitorInfo *all = monitors(display, &count);
  ID first = count ? all[0].name + made : 0;
  if (all) free(all);
  return first;
}

// nobody sees a gamma or another mode there
int XRRGetCrtcGammaSize(void *display, ID crtc) { return 0; }
void *XRRGetCrtcGamma(void *display, ID crtc) { return NULL; }
void *XRRAllocGamma(int size) { return NULL; }
void XRRFreeGamma(void *gamma) {}
void XRRSetCrtcGamma(void *display, ID crtc, void *gamma) {}
int XRRSetCrtcConfig(void *display, ScreenResources *resources, ID crtc, unsigned long time, int x, int y, ID mode, unsigned short rotation, ID *outputs, int count) { return 0; }
