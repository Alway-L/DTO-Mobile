#pragma once
#define WINE_DEFAULT_DEBUG_CHANNEL(x)
#define TRACE(...) do{}while(0)
#define WARN(...) do{}while(0)
#define FIXME(...) do{}while(0)
#define ERR(...) do{}while(0)
static inline const char *wine_dbgstr_w(const void *s){ (void)s; return ""; }
static inline const char *debugstr_w(const void *s){ (void)s; return ""; }
