/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 * pinch.c without libairplay's HID API (dlopen fails, as on this host): it publishes no
 * token, leaves stock reports alone and ignores pinch commands. */
#define CURSOR_PINCH_TESTING 1
#include <assert.h>
#include <stdio.h>
#include "../../native/pinch.c"

static int publishes, handlers;
static uint8_t last[4] = {9, 9, 9, 9};
void bus_set_sticky(uint16_t t, bool s) { assert(t == PINCH_READY && s); }
hook_result_t bus_on(uint16_t t, bus_handler_t h, void *c) { (void)c; assert(t == PINCH_INPUT && h); handlers++; return HOOK_OK; }
void bus_off(uint16_t t) { (void)t; }
hook_result_t bus_send(uint16_t t, uint8_t f, const uint8_t *p, uint32_t n) {
    assert(t == PINCH_READY && f == (BUS_FLAG_BINARY | BUS_FLAG_STICKY) && n == 4);
    memcpy(last, p, 4);
    publishes++;
    return HOOK_OK;
}

static const void *seen;
static size_t seen_len;
static int real_post(void *dev, const void *r, size_t n) { (void)dev; seen = r; seen_len = n; return 0; }

int main(void) {
    cursor_pinch_module.on_init();
    assert(!ready && publishes == 1 && handlers == 1);
    assert(last[0] == 0 && last[1] == 0 && last[2] == 0 && last[3] == 0);
    cursor_pinch_prepare(NULL);                      /* first /info: nothing to upgrade */
    uint8_t stock[5] = {1, 0xab, 0x03, 0x37, 0x01}; /* K3346's 5-byte single-touch report */
    assert(cursor_pinch_intercept_post((void *)1, stock, sizeof(stock), real_post) == 0);
    assert(seen == stock && seen_len == 5);          /* passed through untouched */
    uint8_t cmd[13] = {0, 0, 0, 0, 1, 10, 0, 10, 0, 20, 0, 20, 0};
    command(CMD_PINCH_INPUT, BUS_FLAG_BINARY, cmd, sizeof(cmd), NULL);
    assert(!held);
    cursor_pinch_module.on_shutdown();
    puts("Pinch passive PASS (no HID API: token 0, stock reports untouched, commands ignored)");
    return 0;
}
