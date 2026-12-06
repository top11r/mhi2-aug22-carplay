/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 *
 * CarplayBus client (see bus.h). One thread does everything network: connect with retry,
 * sticky replay, writes (from a small queue, so bus_send never blocks its caller and a
 * SIGPIPE can only reach this thread, which blocks it), reads and dispatch, and the
 * ~1 Hz tick. Frames here are a few bytes; anything that does not fit is dropped. */
#include "bus.h"
#include "logging.h"

#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <pthread.h>
#include <signal.h>
#include <string.h>
#include <sys/select.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <time.h>
#include <unistd.h>

DEFINE_LOG_MODULE(BUS);

#define MAX_FRAME   64u   /* our largest payload is 13 bytes */
#define QUEUE_LEN   32u
#define MAX_TYPES   8u

typedef struct {
    uint16_t type;
    uint8_t flags;
    uint32_t len;
    uint8_t data[MAX_FRAME];
} frame_t;

typedef struct {
    uint16_t type;
    bus_handler_t handler;
    void *ctx;
} handler_t;

static pthread_mutex_t g_lock = PTHREAD_MUTEX_INITIALIZER;      /* queue, sticky, fd */
static pthread_mutex_t g_dispatch = PTHREAD_MUTEX_INITIALIZER;  /* handlers; held while one runs */
static int g_port, g_fd = -1, g_wake[2] = {-1, -1};
static bool g_started;
static uint32_t g_seq;
static frame_t g_queue[QUEUE_LEN];
static unsigned g_head, g_count;
static uint16_t g_sticky_types[MAX_TYPES];
static unsigned g_sticky_type_count;
static frame_t g_sticky[MAX_TYPES];
static bool g_sticky_set[MAX_TYPES];
static handler_t g_handlers[MAX_TYPES];
static bus_tick_cb_t g_tick;

static int sticky_slot(uint16_t type) {
    for (unsigned i = 0; i < g_sticky_type_count; i++)
        if (g_sticky_types[i] == type) return (int)i;
    return -1;
}

void bus_set_sticky(uint16_t type, bool sticky) {
    pthread_mutex_lock(&g_lock);
    int slot = sticky_slot(type);
    if (sticky && slot < 0 && g_sticky_type_count < MAX_TYPES) {
        g_sticky_types[g_sticky_type_count] = type;
        g_sticky_set[g_sticky_type_count++] = false;
    } else if (!sticky && slot >= 0) {
        g_sticky_set[slot] = false;
    }
    pthread_mutex_unlock(&g_lock);
}

hook_result_t bus_on(uint16_t type, bus_handler_t handler, void *ctx) {
    hook_result_t rc = HOOK_ERR_MEMORY;
    pthread_mutex_lock(&g_dispatch);
    for (unsigned i = 0; i < MAX_TYPES; i++) {
        if (g_handlers[i].handler == NULL || g_handlers[i].type == type) {
            g_handlers[i].type = type;
            g_handlers[i].handler = handler;
            g_handlers[i].ctx = ctx;
            rc = HOOK_OK;
            break;
        }
    }
    pthread_mutex_unlock(&g_dispatch);
    return rc;
}

void bus_off(uint16_t type) {
    pthread_mutex_lock(&g_dispatch);
    for (unsigned i = 0; i < MAX_TYPES; i++)
        if (g_handlers[i].handler && g_handlers[i].type == type) g_handlers[i].handler = NULL;
    pthread_mutex_unlock(&g_dispatch);
}

void bus_set_periodic_tick(bus_tick_cb_t cb) {
    pthread_mutex_lock(&g_lock);
    g_tick = cb;
    pthread_mutex_unlock(&g_lock);
}

bool bus_is_connected(void) {
    pthread_mutex_lock(&g_lock);
    bool c = g_fd >= 0;
    pthread_mutex_unlock(&g_lock);
    return c;
}

static void wake(void) {
    if (g_wake[1] >= 0) {
        char b = 1;
        (void)write(g_wake[1], &b, 1);
    }
}

hook_result_t bus_send(uint16_t type, uint8_t flags, const uint8_t *payload, uint32_t len) {
    if (len > MAX_FRAME || (len && !payload)) return HOOK_ERR_PARAM;
    frame_t f;
    f.type = type;
    f.flags = flags;
    f.len = len;
    if (len) memcpy(f.data, payload, len);
    pthread_mutex_lock(&g_lock);
    int slot = sticky_slot(type);
    if (slot >= 0) {
        g_sticky[slot] = f;
        g_sticky_set[slot] = true;
    }
    bool queued = false;
    if (g_fd >= 0 && g_count < QUEUE_LEN) {
        g_queue[(g_head + g_count++) % QUEUE_LEN] = f;
        queued = true;
    }
    pthread_mutex_unlock(&g_lock);
    if (queued) wake();
    return queued || slot >= 0 ? HOOK_OK : HOOK_ERR_IO;
}

static void put32(uint8_t *p, uint32_t v) {
    p[0] = (uint8_t)(v >> 24); p[1] = (uint8_t)(v >> 16); p[2] = (uint8_t)(v >> 8); p[3] = (uint8_t)v;
}

static uint32_t get32(const uint8_t *p) {
    return (uint32_t)p[0] << 24 | (uint32_t)p[1] << 16 | (uint32_t)p[2] << 8 | p[3];
}

/* Whole frame or nothing: a partial write would desync the stream, so it drops the link. */
static bool write_frame(int fd, const frame_t *f, uint8_t extra_flags) {
    uint8_t b[BUS_HEADER_SIZE + MAX_FRAME];
    put32(b, BUS_MAGIC);
    put32(b + 4, ++g_seq);
    b[8] = (uint8_t)(f->type >> 8);
    b[9] = (uint8_t)f->type;
    b[10] = (uint8_t)(f->flags | extra_flags);
    b[11] = 0;
    put32(b + 12, f->len);
    memcpy(b + BUS_HEADER_SIZE, f->data, f->len);
    size_t n = BUS_HEADER_SIZE + f->len;
    ssize_t w = send(fd, b, n, 0);
    return w == (ssize_t)n;
}

static int connect_once(void) {
    int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) return -1;
    struct sockaddr_in a;
    memset(&a, 0, sizeof(a));
    a.sin_family = AF_INET;
    a.sin_port = htons((uint16_t)g_port);
    a.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    if (connect(fd, (struct sockaddr *)&a, sizeof(a)) != 0) {
        close(fd);
        return -1;
    }
    int one = 1;
    (void)setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, &one, sizeof(one));
    (void)fcntl(fd, F_SETFL, fcntl(fd, F_GETFL) | O_NONBLOCK);
    return fd;
}

static void drop_link(const char *why) {
    pthread_mutex_lock(&g_lock);
    if (g_fd >= 0) {
        close(g_fd);
        g_fd = -1;
        LOG_INFO(LOG_MODULE, "port %d disconnected (%s)", g_port, why);
    }
    g_count = 0;
    pthread_mutex_unlock(&g_lock);
}

static void dispatch(const uint8_t *frame, uint32_t len) {
    uint16_t type = (uint16_t)(frame[8] << 8 | frame[9]);
    pthread_mutex_lock(&g_dispatch);
    for (unsigned i = 0; i < MAX_TYPES; i++) {
        if (g_handlers[i].handler && g_handlers[i].type == type) {
            g_handlers[i].handler(type, frame[10], frame + BUS_HEADER_SIZE, len, g_handlers[i].ctx);
            break;
        }
    }
    pthread_mutex_unlock(&g_dispatch);
}

static uint64_t now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t)ts.tv_sec * 1000u + (uint64_t)ts.tv_nsec / 1000000u;
}

static void *bus_thread(void *arg) {
    (void)arg;
    static uint8_t in[BUS_HEADER_SIZE + BUS_MAX_PAYLOAD];
    size_t have = 0;
    uint64_t next_tick = now_ms() + 1000u, next_connect = 0;
    for (;;) {
        uint64_t now = now_ms();
        if (now >= next_tick) {
            next_tick = now + 1000u;
            pthread_mutex_lock(&g_lock);
            bus_tick_cb_t tick = g_tick;
            pthread_mutex_unlock(&g_lock);
            if (tick) tick();
        }
        int fd;
        pthread_mutex_lock(&g_lock);
        fd = g_fd;
        pthread_mutex_unlock(&g_lock);
        if (fd < 0 && now >= next_connect) {
            next_connect = now + 1000u;
            int c = connect_once();
            if (c >= 0) {
                have = 0;
                pthread_mutex_lock(&g_lock);
                g_fd = fd = c;
                g_count = 0;
                bool ok = true;
                for (unsigned i = 0; i < g_sticky_type_count && ok; i++)
                    if (g_sticky_set[i]) ok = write_frame(c, &g_sticky[i], BUS_FLAG_REPLAY);
                pthread_mutex_unlock(&g_lock);
                LOG_INFO(LOG_MODULE, "port %d connected", g_port);
                if (!ok) drop_link("sticky replay");
            }
        }
        /* Drain the send queue. */
        for (;;) {
            frame_t f;
            pthread_mutex_lock(&g_lock);
            bool any = g_fd >= 0 && g_count > 0;
            if (any) {
                f = g_queue[g_head];
                g_head = (g_head + 1) % QUEUE_LEN;
                g_count--;
            }
            fd = g_fd;
            pthread_mutex_unlock(&g_lock);
            if (!any) break;
            if (!write_frame(fd, &f, 0)) {
                drop_link("write");
                fd = -1;
                break;
            }
        }
        fd_set rd;
        FD_ZERO(&rd);
        FD_SET(g_wake[0], &rd);
        int maxfd = g_wake[0];
        if (fd >= 0) {
            FD_SET(fd, &rd);
            if (fd > maxfd) maxfd = fd;
        }
        uint64_t until = next_tick;
        if (fd < 0 && next_connect < until) until = next_connect;
        now = now_ms();
        uint64_t wait = until > now ? until - now : 0;
        struct timeval tv = { (time_t)(wait / 1000u), (suseconds_t)((wait % 1000u) * 1000u) };
        if (select(maxfd + 1, &rd, NULL, NULL, &tv) < 0) {
            if (errno != EINTR) usleep(100000);
            continue;
        }
        if (FD_ISSET(g_wake[0], &rd)) {
            char b[64];
            while (read(g_wake[0], b, sizeof(b)) > 0) {
            }
        }
        if (fd >= 0 && FD_ISSET(fd, &rd)) {
            ssize_t r = recv(fd, in + have, sizeof(in) - have, 0);
            if (r == 0 || (r < 0 && errno != EAGAIN && errno != EINTR)) {
                drop_link(r == 0 ? "closed" : "read");
                continue;
            }
            if (r > 0) have += (size_t)r;
            while (have >= BUS_HEADER_SIZE) {
                uint32_t len = get32(in + 12);
                if (get32(in) != BUS_MAGIC || len > BUS_MAX_PAYLOAD) {
                    drop_link("bad frame");
                    have = 0;
                    break;
                }
                if (have < BUS_HEADER_SIZE + len) break;
                dispatch(in, len);
                size_t used = BUS_HEADER_SIZE + len;
                memmove(in, in + used, have - used);
                have -= used;
            }
        }
    }
    return NULL;
}

hook_result_t bus_init_port(int port) {
    pthread_mutex_lock(&g_lock);
    if (g_started) {
        pthread_mutex_unlock(&g_lock);
        return HOOK_OK;
    }
    g_port = port;
    if (pipe(g_wake) != 0) {
        pthread_mutex_unlock(&g_lock);
        return HOOK_ERR_IO;
    }
    (void)fcntl(g_wake[0], F_SETFL, fcntl(g_wake[0], F_GETFL) | O_NONBLOCK);
    (void)fcntl(g_wake[1], F_SETFL, fcntl(g_wake[1], F_GETFL) | O_NONBLOCK);
    /* The thread inherits a mask with SIGPIPE blocked: a dead peer never kills the host process. */
    sigset_t block, old;
    sigemptyset(&block);
    sigaddset(&block, SIGPIPE);
    pthread_sigmask(SIG_BLOCK, &block, &old);
    pthread_t tid;
    int rc = pthread_create(&tid, NULL, bus_thread, NULL);
    pthread_sigmask(SIG_SETMASK, &old, NULL);
    if (rc == 0) {
        pthread_detach(tid);
        g_started = true;
    }
    pthread_mutex_unlock(&g_lock);
    return rc == 0 ? HOOK_OK : HOOK_ERR_INIT;
}
