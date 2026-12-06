/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 LuKa (@LuKa_dev) - the CarplayBus wire format (hook/framework/bus_protocol.h)
 * Copyright (C) 2026 top11r - only the frames the cursor and pinch use
 *
 * [u32 MAGIC][u32 seq][u16 type][u8 flags][u8 reserved][u32 len][payload], big-endian. */
#ifndef TOUCH_BUS_PROTOCOL_H
#define TOUCH_BUS_PROTOCOL_H

#define BUS_MAGIC        0x43504842u  /* "CPHB" */
#define BUS_HEADER_SIZE  16u
#define BUS_MAX_PAYLOAD  4096u

#define BUS_FLAG_STICKY  0x01u
#define BUS_FLAG_BINARY  0x02u
#define BUS_FLAG_REPLAY  0x04u

/* One server per channel in touch_cursor.jar (CarplayBus.PORT_*). */
#define BUS_PORT_CURSOR  19812
#define BUS_PORT_PINCH   19813

#define EVT_PINCH_READY  0x0042  /* sticky binary [u32 BE token] */
#define EVT_CURSOR_READY 0x0043  /* sticky binary [u8 0=off 1=ready] */
#define CMD_PINCH_INPUT  0x011C  /* binary [u32 BE tok][u8 op][4*u16 LE] */
#define CMD_CURSOR_STATE 0x011D  /* binary [u8 flags][u16 LE x][u16 LE y][u8 alpha][4 reserved] */
#endif
