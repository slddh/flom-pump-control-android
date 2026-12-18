#!/usr/bin/env python3
"""Create the FLOM desktop icon using only Python's standard library."""
from math import hypot
from pathlib import Path
import struct
import zlib

OUT = Path(__file__).resolve().parent

def png(size: int) -> bytes:
    # Supersampled signed-distance rendering gives smooth rounded corners and droplet.
    scale, n = 4, size * 4
    pixels = bytearray()
    bg = (0x075B60, 0xFFFFFF)
    def rgb(hexv): return tuple((hexv >> s) & 255 for s in (16, 8, 0))
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            sums = [0, 0, 0, 0]
            for sy in range(scale):
                for sx in range(scale):
                    px = x + (sx + .5) / scale
                    py = y + (sy + .5) / scale
                    # Rounded-square tile
                    cx, cy = size/2, size/2
                    rad = size * .235
                    qx, qy = abs(px-cx)-(cx-rad), abs(py-cy)-(cy-rad)
                    boxd = hypot(max(qx, 0), max(qy, 0)) + min(max(qx,qy), 0) - rad
                    color = rgb(bg[0]) if boxd <= 0 else (0,0,0)
                    alpha = 255 if boxd <= 0 else 0
                    # White water droplet, vertically centered. Elliptical body + pointed crown.
                    dx, dy = (px-cx)/(size*.19), (py-size*.51)/(size*.245)
                    body = dx*dx + (dy+.13)**2 <= 1
                    # Pointed top via a tapered cone
                    cone = py < size*.48 and py > size*.255 and abs(px-cx) < (size*.19)*(size*.48-py)/(size*.225)
                    if alpha and (body or cone): color, alpha = (255,255,255),255
                    sums[0]+=color[0]*alpha; sums[1]+=color[1]*alpha; sums[2]+=color[2]*alpha; sums[3]+=alpha
            count=scale*scale
            a=sums[3]//count
            row.extend((sums[0]//(255*count),sums[1]//(255*count),sums[2]//(255*count),a))
        pixels.extend(row)
    def chunk(kind, data):
        body=kind+data
        return struct.pack('>I',len(data))+body+struct.pack('>I',zlib.crc32(body)&0xffffffff)
    return (b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',size,size,8,6,0,0,0))+
            chunk(b'IDAT',zlib.compress(bytes(pixels),9))+chunk(b'IEND',b''))

sizes=(16,24,32,48,64,128,256)
images=[png(s) for s in sizes]
header=struct.pack('<HHH',0,1,len(sizes))
offset=6+16*len(sizes)
entries=[]
for s,img in zip(sizes,images):
    entries.append(struct.pack('<BBBBHHII',0 if s==256 else s,0 if s==256 else s,0,0,1,32,len(img),offset))
    offset+=len(img)
(OUT/'flom.ico').write_bytes(header+b''.join(entries)+b''.join(images))
(OUT/'flom-256.png').write_bytes(images[-1])
print(f'Wrote flom.ico with {len(sizes)} sizes')
