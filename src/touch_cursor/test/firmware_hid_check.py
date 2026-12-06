# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (c) 2026 LuKa (@LuKa_dev) - the method (tests/test_cursor_firmware_hid.py, mib2q-carplay-rgi)
# Copyright (C) 2026 top11r - the K3346 builders and PLT lookup
#
# Usage: python3 -I test/firmware_hid_check.py <K3346 libairplay.so>   (needs pyelftools, unicorn)
import struct, sys
from elftools.elf.elffile import ELFFile
from unicorn import Uc, UC_ARCH_ARM, UC_MODE_ARM, UC_HOOK_CODE
from unicorn.arm_const import *

path = sys.argv[1]
vm = Uc(UC_ARCH_ARM, UC_MODE_ARM)
with open(path, 'rb') as src:
    elf = ELFFile(src)
    segs = [s for s in elf.iter_segments() if s['p_type'] == 'PT_LOAD']
    end = max(s['p_vaddr'] + s['p_memsz'] for s in segs)
    vm.mem_map(0, (end + 4095) & ~4095)
    for s in segs: vm.mem_write(s['p_vaddr'], s.data())
    dyn = elf.get_section_by_name('.dynsym')
    syms = {s.name: s['st_value'] for s in dyn.iter_symbols()}
    plt = elf.get_section_by_name('.plt')
    relplt = elf.get_section_by_name('.rel.plt')
    names = [dyn.get_symbol(r['r_info_sym']).name for r in relplt.iter_relocations()]
    plt_lo, plt_hi = plt['sh_addr'], plt['sh_addr'] + plt['sh_size']
heap, sp, stop = 0x1000000, 0x10f0000, 0x10ff000
vm.mem_map(heap, 0x100000)
R = (UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3)
arena = heap + 0x1000
seen = set()
def ext(cpu, addr, size, _):
    global arena
    i = (addr - plt_lo - 20) // 12
    if (addr - plt_lo - 20) % 12 or not 0 <= i < len(names):
        return
    name = names[i]; seen.add(name)
    a, b, c = (cpu.reg_read(r) for r in R[:3])
    res = 0
    if name in ('malloc', 'calloc'):
        n = a if name == 'malloc' else a * b
        res = arena; arena += (n + 7) & ~7; cpu.mem_write(res, bytes(n))
    elif name == 'memset': cpu.mem_write(a, bytes([b & 255]) * c); res = a
    elif name == 'memcpy': cpu.mem_write(a, bytes(cpu.mem_read(b, c))); res = a
    elif name in ('free',) or 'Log' in name or 'log' in name: pass
    else: raise AssertionError('unexpected call ' + name)
    cpu.reg_write(UC_ARM_REG_R0, res)
    cpu.reg_write(UC_ARM_REG_PC, cpu.reg_read(UC_ARM_REG_LR))
vm.hook_add(UC_HOOK_CODE, ext, begin=plt_lo, end=plt_hi)
def call(name, args):
    for r, v in zip(R, args): vm.reg_write(r, v)
    vm.reg_write(UC_ARM_REG_SP, sp); vm.reg_write(UC_ARM_REG_LR, stop)
    for k, v in enumerate(args[4:]): vm.mem_write(sp + 4 * k, struct.pack('<I', v))
    start = syms[name]
    vm.emu_start(start | 0, stop, count=50000)
    assert vm.reg_read(UC_ARM_REG_PC) == stop
    return vm.reg_read(UC_ARM_REG_R0)

# HIDSingleTouchScreenCreateDescriptor(uint8_t **out, size_t *outLen, uint16_t w, uint16_t h)
rc = call('HIDSingleTouchScreenCreateDescriptor', [heap, heap + 4, 1024, 480])
ptr, n = struct.unpack('<II', vm.mem_read(heap, 8))
desc = bytes(vm.mem_read(ptr, n))
print('descriptor rc=%d len=%d %s' % (rc, n, desc.hex(' ')))
# HIDSingleTouchScreenFillReport(uint8_t report[5], uint8_t buttons, uint16_t x, uint16_t y)
for buttons in (1, 0):
    vm.mem_write(heap + 64, bytes(8))
    call('HIDSingleTouchScreenFillReport', [heap + 64, buttons, 939, 311])
    rep = bytes(vm.mem_read(heap + 64, 8))
    print('report buttons=%d %s' % (buttons, rep.hex(' ')))
    assert rep[:5] == struct.pack('<BHH', buttons, 939, 311) and rep[5:] == bytes(3), rep
print('external calls:', sorted(seen))
print('K3346 ARM HID PASS: 5-byte single-touch report [buttons][x LE][y LE]')
