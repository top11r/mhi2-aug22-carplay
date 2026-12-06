/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 * bus.c against a stand-in for touch_cursor.jar's server: sticky replay on connect (with
 * the REPLAY flag), a live send, inbound dispatch, bus_off, and reconnect after a drop. */
#include "framework/bus.h"
#include "framework/logging.h"
#include <arpa/inet.h>
#include <assert.h>
#include <netinet/in.h>
#include <stdio.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>

static volatile int got;
static void on_cmd(uint16_t t, uint8_t f, const uint8_t *p, uint32_t n, void *ctx) {
    assert(t == CMD_CURSOR_STATE && f == BUS_FLAG_BINARY && n == 2 && p[0] == 7 && p[1] == 9 && ctx == (void *)&got);
    got++;
}

static void read_full(int fd, uint8_t *b, size_t n) {
    while (n) { ssize_t r = recv(fd, b, n, 0); assert(r > 0); b += r; n -= (size_t)r; }
}

static void expect(int fd, uint16_t type, uint8_t flags, uint8_t v) {
    uint8_t h[BUS_HEADER_SIZE + 1];
    read_full(fd, h, sizeof(h));
    assert(h[0] == 0x43 && h[1] == 0x50 && h[2] == 0x48 && h[3] == 0x42);
    assert(((h[8] << 8) | h[9]) == type && h[10] == flags && h[15] == 1 && h[16] == v);
}

int main(void) {
    int ls = socket(AF_INET, SOCK_STREAM, 0), one = 1;
    setsockopt(ls, SOL_SOCKET, SO_REUSEADDR, &one, sizeof(one));
    struct sockaddr_in a; memset(&a, 0, sizeof(a));
    a.sin_family = AF_INET; a.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    assert(bind(ls, (struct sockaddr *)&a, sizeof(a)) == 0 && listen(ls, 1) == 0);
    socklen_t al = sizeof(a); getsockname(ls, (struct sockaddr *)&a, &al);

    uint8_t zero = 0, ready = 1;
    bus_set_sticky(EVT_CURSOR_READY, true);
    assert(bus_send(EVT_CURSOR_READY, BUS_FLAG_BINARY | BUS_FLAG_STICKY, &zero, 1) == HOOK_OK);
    assert(bus_send(EVT_PINCH_READY, BUS_FLAG_BINARY, &zero, 1) == HOOK_ERR_IO); /* not sticky, not connected */
    assert(bus_on(CMD_CURSOR_STATE, on_cmd, (void *)&got) == HOOK_OK);
    assert(bus_init_port(ntohs(a.sin_port)) == HOOK_OK);

    int c = accept(ls, NULL, NULL);
    expect(c, EVT_CURSOR_READY, BUS_FLAG_BINARY | BUS_FLAG_STICKY | BUS_FLAG_REPLAY, 0);
    for (int i = 0; i < 100 && !bus_is_connected(); i++) usleep(10000);
    assert(bus_send(EVT_CURSOR_READY, BUS_FLAG_BINARY | BUS_FLAG_STICKY, &ready, 1) == HOOK_OK);
    expect(c, EVT_CURSOR_READY, BUS_FLAG_BINARY | BUS_FLAG_STICKY, 1);

    uint8_t cmd[BUS_HEADER_SIZE + 2] = {0x43, 0x50, 0x48, 0x42, 0, 0, 0, 1,
        CMD_CURSOR_STATE >> 8, CMD_CURSOR_STATE & 255, BUS_FLAG_BINARY, 0, 0, 0, 0, 2, 7, 9};
    send(c, cmd, sizeof(cmd), 0);
    for (int i = 0; i < 100 && !got; i++) usleep(10000);
    assert(got == 1);
    bus_off(CMD_CURSOR_STATE);
    send(c, cmd, sizeof(cmd), 0);
    usleep(100000);
    assert(got == 1);

    close(c); /* the jar restarts: the client comes back and replays the latest sticky */
    c = accept(ls, NULL, NULL);
    expect(c, EVT_CURSOR_READY, BUS_FLAG_BINARY | BUS_FLAG_STICKY | BUS_FLAG_REPLAY, 1);
    close(c);
    puts("Bus PASS (sticky replay, live send, dispatch, bus_off, reconnect)");
    return 0;
}
