/* Host build on macOS only: no CLOCK_MONOTONIC condvars there (Linux and QNX have them). */
#ifdef __APPLE__
#include <errno.h>
#include <pthread.h>
#define pthread_condattr_setclock(attr, clock) ((void)(attr), (void)(clock), ENOTSUP)
#endif
