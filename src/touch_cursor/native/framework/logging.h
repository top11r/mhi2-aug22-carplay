/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 * luka-dev's LOG_* names over one append-only file in RAM, capped in size. */
#ifndef TOUCH_LOGGING_H
#define TOUCH_LOGGING_H
#include "common.h"

/* The binary sets the file before its first log line. */
void log_open(const char *path);
void log_write(const char *level, const char *module, const char *fmt, ...)
    __attribute__((format(printf, 3, 4)));

/* Per-frame perf lines, only with the trace marker chefranov's and our hooks share. */
bool log_verbose(void);

#define DEFINE_LOG_MODULE(name) static const char *LOG_MODULE = #name
#define LOG_DEBUG(module, fmt, ...) ((void)0)
#define LOG_INFO(module, fmt, ...)  log_write("INFO", module, fmt, ##__VA_ARGS__)
#define LOG_WARN(module, fmt, ...)  log_write("WARN", module, fmt, ##__VA_ARGS__)
#define LOG_ERROR(module, fmt, ...) log_write("ERROR", module, fmt, ##__VA_ARGS__)
#endif
