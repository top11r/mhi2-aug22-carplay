/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 * A CarplayBus client under luka-dev's bus_* names: connects to touch_cursor.jar's
 * server on one port, reconnects after a drop, replays sticky frames on each connect,
 * dispatches inbound frames to handlers on its reader thread, and ticks ~1 Hz. */
#ifndef TOUCH_BUS_H
#define TOUCH_BUS_H
#include "common.h"
#include "bus_protocol.h"

typedef void (*bus_handler_t)(uint16_t type, uint8_t flags,
                              const uint8_t *payload, uint32_t len, void *ctx);
typedef void (*bus_tick_cb_t)(void);

/* Starts the connector/reader thread for 127.0.0.1:port. Once per process. */
hook_result_t bus_init_port(int port);
bool bus_is_connected(void);
void bus_set_sticky(uint16_t type, bool sticky);
hook_result_t bus_on(uint16_t type, bus_handler_t handler, void *ctx);
/* Synchronous: no dispatch of `type` runs once it returns. */
void bus_off(uint16_t type);
/* Never blocks on the network: a frame that does not fit the socket now is dropped
 * (a sticky one is still replayed on the next connect). */
hook_result_t bus_send(uint16_t type, uint8_t flags, const uint8_t *payload, uint32_t len);
void bus_set_periodic_tick(bus_tick_cb_t cb);
#endif
