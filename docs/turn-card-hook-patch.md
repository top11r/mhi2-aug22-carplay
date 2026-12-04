# Turn card position: libcarplay_hook.so patch

Change `add-cockpit-turn-card-position` (design D1, D2, D4). The hook is chefranov's prebuilt
v1.1.13 without source; ours = his build + asserted patches.

- Source of the cave: `private-chefranov-k3346-src/tools/turn_card_cave.S` (flat image at the
  hook's addresses: `arm-none-eabi-as` + `objcopy -O binary`).
- Patcher: `private-chefranov-k3346-src/tools/patch_carplay_hook.py <his v1.1.13> <out>`; input
  = `mhi2-au37x-carplay/bin/libcarplay_hook.so` (word at 0x12cb0 = `e2840f72`). Every word is
  asserted, every block by the sha256 of the bytes it replaces; a patched input is refused.
- Output differs from the previous shipped hook only at 0xbc7c–0xbcfb, 0xbe44–0xbed7, 0xfaa8,
  0x1013c. No relocation targets those ranges. Both stb_image functions have no caller.

## What it does

On a view swap (view loop `fcn.0000f9b0`, after `updateViewArea`, `[sp,0x44]` = new index):

1. Path pointer of string #0x15 (`0x219f68`, read only by `fcn.0000e2e8`) := `/mnt/app/altscreen_url`
   for the big view, `/mnt/app/altscreen_url_small` for Sport and Classic. Every later address
   read (connect, `suggestUI`, back-to-phone, no-frames) uses the current view's file.
2. Address = `e2e8()`. Small file missing → big file. No file → stop (as before the patch).
3. If the view loop already showed a `suggestUI` address (`[sp,0xe0]`) and it differs: copy the
   address there (back-to-phone resends that copy) and send `showUI` + `forceKeyFrame`.
4. Back to the loop head 0xfe48. Registers used: r0–r5, lr (r4 reloaded, r5 dead there).

0xfaa8 makes the loop start with last index -1, so every session runs this once on its first
pass and drops the path left by the previous session.

## r2 disassembly of the output

```
0x0000faa4      c0b99fe5       ldr fp, [0x0001046c]
0x0000faa8      0010e0e3       mvn r1, 0
0x0001013c      ceeeffea       b sym.stbi_load_from_callbacks
;-- stbi_load_from_callbacks:
0x0000bc7c      70409fe5       ldr r4, [0x0000bcf4]
0x0000bc80      04408fe0       add r4, pc, r4
0x0000bc84      6c509fe5       ldr r5, [0x0000bcf8]
0x0000bc88      05508fe0       add r5, pc, r5
0x0000bc8c      44009de5       ldr r0, [sp, 0x44]
0x0000bc90      000050e3       cmp r0, 0
0x0000bc94      18108512       addne r1, r5, 0x18
0x0000bc98      0510a001       moveq r1, r5
0x0000bc9c      001084e5       str r1, [r4]
0x0000bca0      900900eb       bl 0xe2e8
0x0000bca4      000050e3       cmp r0, 0
0x0000bca8      0600001a       bne 0xbcc8
0x0000bcac      000094e5       ldr r0, [r4]
0x0000bcb0      050050e1       cmp r0, r5
0x0000bcb4      7d00000a       beq 0xbeb0
0x0000bcb8      005084e5       str r5, [r4]
0x0000bcbc      890900eb       bl 0xe2e8
0x0000bcc0      000050e3       cmp r0, 0
0x0000bcc4      7900000a       beq 0xbeb0
0x0000bcc8      0050a0e1       mov r5, r0
0x0000bccc      e0408de2       add r4, sp, 0xe0
0x0000bcd0      0000d4e5       ldrb r0, [r4]
0x0000bcd4      000050e3       cmp r0, 0
0x0000bcd8      7400000a       beq 0xbeb0
0x0000bcdc      0400a0e1       mov r0, r4
0x0000bce0      0510a0e1       mov r1, r5
0x0000bce4      0dd9ffeb       bl sym.imp.strcmp
0x0000bce8      000050e3       cmp r0, 0
0x0000bcec      6f00000a       beq 0xbeb0
0x0000bcf0      610000ea       b 0xbe7c
0x0000bcf4      e0e22000       eoreq lr, r0, r0, ror 5
0x0000bcf8      b4010000       strheq r0, [r0], -r4
/mnt/app/altscreen_url
/mnt/app/altscreen_url_small
0x0000be7c      0400a0e1       mov r0, r4
0x0000be80      0510a0e1       mov r1, r5
0x0000be84      dcd7ffeb       bl sym.imp.strcpy
0x0000be88      20009de5       ldr r0, [sp, 0x20]
0x0000be8c      20109fe5       ldr r1, [0x0000beb4]
0x0000be90      01108fe0       add r1, pc, r1
0x0000be94      0420a0e1       mov r2, r4
0x0000be98      200700eb       bl 0xdb20
0x0000be9c      20009de5       ldr r0, [sp, 0x20]
0x0000bea0      10109fe5       ldr r1, [0x0000beb8]
0x0000bea4      01108fe0       add r1, pc, r1
0x0000bea8      0020a0e3       mov r2, 0
0x0000beac      1b0700eb       bl 0xdb20
0x0000beb4      40c20000       andeq ip, r0, r0, asr 4
0x0000beb8      c4ba0000       andeq fp, r0, r4, asr 21
```
