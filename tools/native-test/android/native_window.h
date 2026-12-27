#pragma once
typedef struct ANativeWindow { int width, height; } ANativeWindow;
static inline int ANativeWindow_getWidth(ANativeWindow *p) {return p->width;}
static inline int ANativeWindow_getHeight(ANativeWindow *p) {return p->height;}
