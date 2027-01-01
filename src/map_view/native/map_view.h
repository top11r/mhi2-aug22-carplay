/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r */
#ifndef MAP_VIEW_H
#define MAP_VIEW_H

/* The CFLite functions used, as libairplay.so exports them (same shapes as CoreFoundation's). */
typedef struct {
    void *(*str)(void *alloc, const char *text, unsigned int encoding);
    void *(*num)(void *alloc, long type, const void *value);
    unsigned char (*num_get)(const void *number, long type, void *value);
    void (*release)(const void *object);
    unsigned long (*type_of)(const void *object);
    unsigned long (*dict_type)(void);
    void *(*dict_new)(void *alloc, long capacity, const void *key_cb, const void *value_cb);
    long (*dict_count)(const void *dict);
    void (*dict_all)(const void *dict, const void **keys, const void **values);
    const void *(*dict_get)(const void *dict, const void *key);
    void (*dict_set)(void *dict, const void *key, const void *value);
    unsigned long (*array_type)(void);
    void *(*array_new)(void *alloc, long capacity, const void *callbacks);
    long (*array_count)(const void *array);
    const void *(*array_at)(const void *array, long index);
    void (*array_add)(void *array, const void *value);
    const void *key_cb, *value_cb, *array_cb;
    const void *no; /* kCFLBooleanFalse */
} map_view_cf;

/* Adds "displayPanels" to a mutable /info dictionary; 1 if added, 0 if info is unchanged. */
int map_view_extend(const map_view_cf *cf, void *info);

#endif
