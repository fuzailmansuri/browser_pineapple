import math,sys
O=sys.argv[1]
def leaf(tx,ty,w,bx=54,by=46,b=0):
    dx,dy=tx-bx,ty-by;L=math.hypot(dx,dy);nx,ny=-dy/L,dx/L;mx,my=bx+dx*.5+nx*b,by+dy*.5+ny*b
    return f'M{bx},{by}Q{mx+nx*w:.2f},{my+ny*w:.2f} {tx},{ty}Q{mx-nx*w:.2f},{my-ny*w:.2f} {bx},{by}Z'
H='<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="512" height="512"><defs><clipPath id="r"><rect x="18" y="18" width="72" height="72" rx="17"/></clipPath>%s</defs><g clip-path="url(#r)">%s</g></svg>'
# 1 Slice: a ring cut from the fruit, seen from above. Twelve soft lobes, one hole.
def lobes(R,a,n,k=360): return 'M'+'L'.join(f'{54+(R+a*abs(math.cos(n*t/2))**.7)*math.sin(t):.2f},{54-(R+a*abs(math.cos(n*t/2))**.7)*math.cos(t):.2f}' for t in (2*math.pi*i/k for i in range(k)))+'Z'
ray=''.join(f'<path d="M{54+14.5*math.sin(t):.2f},{54-14.5*math.cos(t):.2f}L{54+20*math.sin(t):.2f},{54-20*math.cos(t):.2f}" stroke="#F2A100" stroke-width="2.6" stroke-linecap="round"/>' for t in (2*math.pi*(i+.5)/10 for i in range(10)))
open(O+'/1-slice.svg','w').write(H%('',f'<path d="M18,18h72v72h-72z" fill="#0E3B2E"/><path fill-rule="evenodd" d="{lobes(23.2,3.2,10)}M54,45.5a8.5,8.5 0 1 0 .01,0Z" fill="#FFC71F"/>{ray}'))
# 2 Crown: flat and bold, three leaves and two cuts.
b='M54,45C66,45 71,53 71,63C71,75 63.5,82 54,82C44.5,82 37,75 37,63C37,53 42,45 54,45Z'
cut=''.join(f'<path d="{d}" stroke="#FFC933" stroke-width="3.4" fill="none"/>' for d in ('M32,58L60,86','M44,42L76,74','M76,58L48,86','M64,42L32,74'))
lv=''.join(f'<path d="{leaf(x,y,w,by=47,b=q)}" fill="#12402F" stroke="#12402F" stroke-width="1.6" stroke-linejoin="round"/>' for x,y,w,q in ((40,31,5.5,3),(68,31,5.5,-3),(54,24.5,7,0)))
open(O+'/2-crown.svg','w').write(H%(f'<clipPath id="b"><path d="{b}"/></clipPath>',f'<path d="M18,18h72v72h-72z" fill="#FFC933"/>{lv}<path d="{b}" fill="#12402F"/><g clip-path="url(#b)">{cut}</g>'))
# 3 Glass: clear layers over a warm sky.
d='<linearGradient id="s" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#FFD54A"/><stop offset=".55" stop-color="#FF8A3D"/><stop offset="1" stop-color="#F0486A"/></linearGradient><linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".95"/><stop offset="1" stop-color="#fff" stop-opacity=".5"/></linearGradient><linearGradient id="e" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fff"/><stop offset=".5" stop-color="#fff" stop-opacity=".15"/><stop offset="1" stop-color="#fff" stop-opacity=".8"/></linearGradient>'
gl=''.join(f'<path d="{leaf(x,y,w,by=50,b=q)}" fill="#fff" fill-opacity=".62" stroke="#fff" stroke-opacity=".7" stroke-width=".7" stroke-linejoin="round"/>' for x,y,w,q in ((38,33,7,4),(70,33,7,-4),(54,25,9,0)))
open(O+'/3-glass.svg','w').write(H%(d,f'<path d="M18,18h72v72h-72z" fill="url(#s)"/>{gl}<rect x="37" y="45" width="34" height="38" rx="16.5" fill="url(#g)" stroke="url(#e)" stroke-width="1.1"/>'+''.join(f'<rect x="{x-3}" y="{y-3}" width="6" height="6" rx="1.8" transform="rotate(45 {x} {y})" fill="#FF7A3D" fill-opacity=".8"/>' for x,y in ((54,55),(46.5,64),(61.5,64),(54,73)))))
