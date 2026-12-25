import math,json
from draw import P,mix,G
def leaf(cx,cy,ang,L,W,fill,curl=0):
    a=math.radians(ang); f=lambda x,y:f'{cx+x*math.cos(a)-y*math.sin(a):.1f},{cy+x*math.sin(a)+y*math.cos(a):.1f}'
    return f'<path d="M{f(0,L*.13)}C{f(-W*.62,-L*.02)} {f(-W*.62,-L*.5)} {f(curl,-L)}C{f(W*.62,-L*.5)} {f(W*.62,-L*.02)} {f(0,L*.13)}Z" fill="{fill}"/>'
ease=lambda x:1-(1-max(0,min(1,x)))**4
def spring(t,f=9,z=.55):
    if t<=0: return 0
    w=f*math.sqrt(1-z*z); return 1-math.exp(-z*f*t)*(math.cos(w*t)+z*f/w*math.sin(w*t))
def crown(cx,cy,open=1,s=1):
    o=''
    for k,(a,L,W,g,c) in enumerate(((-62,120,58,'g3',-12),(62,120,58,'g3',12),(-33,150,64,'g2',-6),(33,150,64,'g2',6),(0,172,74,'g1',0))):
        q=open if not callable(open) else open(k)
        o+=leaf(cx,cy,a*q,max(1,L*s*q),W*s*min(1,q),f'url(#{g})',c*s)
    return o
N=7;ST=math.pi/N
def tiles(cx,cy,R,spin,glow):
    def pt(u,v):
        lon=(u+v)*ST+spin; lat=2*math.atan(math.exp((v-u)*ST))-math.pi/2; t=.20
        x,y,z=math.cos(lat)*math.sin(lon),math.sin(lat),math.cos(lat)*math.cos(lon)
        return x,y*math.cos(t)-z*math.sin(t),y*math.sin(t)+z*math.cos(t)
    o=''; e=.5; lit=None
    for i in range(-9,10):
        for j in range(-9,10):
            if not -N<i+j<=N or abs(i-j)>8: continue
            if pt(i,j)[2]<-.35: continue
            r=[]
            for a,b,dx,dy in((-e,-e,1,0),(e,-e,0,1),(e,e,-1,0),(-e,e,0,-1)):
                for k in range(10): r.append(pt(i+a+dx*2*e*k/10,j+b+dy*2*e*k/10))
            if max(q[2] for q in r)<.03: continue
            r=[(x/math.hypot(x,y),y/math.hypot(x,y)) if z<0 else (x,y) for x,y,z in r]
            c=pt(i,j); l=max(0,-.45*c[0]+.62*c[1]+.64*c[2])
            col=mix('#F2700F','#FFDF55',l**1.25)
            if (i,j)==(0,0): col=mix(col,'#ffffff',glow)
            pts=[(cx+R*x,cy-R*y) for x,y in r]
            if (i,j)==(0,0): lit=pts
            o+=f'<path d="{P(pts)}" fill="{col}" stroke="{col}" stroke-width="1.2"/>'
    # the grid itself: even lines that wind around like a pineapple's skin
    for fam in (0,1):
        for m in range(-2*N,2*N):
            run=[]
            def end():
                nonlocal o,run
                if len(run)>1: o+='<path d="M'+'L'.join(f'{x:.1f},{y:.1f}' for x,y in run)+'" fill="none" stroke="#C24A0A" stroke-width="7.5" stroke-linecap="round"/>'
                run=[]
            for q in range(-150,151):
                w=q/20; u,v=(m+.5,w) if fam else (w,m+.5)
                if not -N-.5<u+v<=N+.5 or abs(v-u)>7: end(); continue
                x,y,z=pt(u,v)
                if z<-.02: end(); continue
                run.append((cx+R*x,cy-R*y))
            end()
    if lit: lit=[(cx+(1)*(x-cx),y) for x,y in lit]; mx=sum(p[0] for p in lit)/len(lit); my=sum(p[1] for p in lit)/len(lit); lit=[(mx+(x-mx)*.84,my+(y-my)*.84) for x,y in lit]
    return o,lit
DEFS=G+'<radialGradient id="b1" cx=".5" cy=".3" r=".9"><stop stop-color="#2450B8"/><stop offset="1" stop-color="#0B1445"/></radialGradient><radialGradient id="shade" cx=".36" cy=".28" r=".8"><stop offset=".5" stop-color="#7A2000" stop-opacity="0"/><stop offset="1" stop-color="#7A2000" stop-opacity=".55"/></radialGradient><radialGradient id="hl" cx=".34" cy=".2" r=".42"><stop stop-color="#fff" stop-opacity=".42"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></radialGradient>'
def frame(t=None,bg=True):
    cx,cy,R=256,316,146
    if t is None: spin,glow,op,sc,grow=0,1,1,1,0
    else: spin=-7.0*(1-ease(t/1.7)); glow=max(0,min(1,(t-1.45)/.25)); op=lambda k:spring(t-.75-.07*(4-k)); sc=spring(t-.05,8,.7); grow=max(0,min(1,(t-2.35)/.55))**3
    b,lit=tiles(cx,cy,R,spin,glow)
    s=(f'<rect width="512" height="512" fill="url(#b1)"/>' if bg else '')
    s+=f'<g transform="translate({cx} {cy}) scale({max(.001,sc)}) translate({-cx} {-cy})"><clipPath id="gc"><circle cx="{cx}" cy="{cy}" r="{R}"/></clipPath><circle cx="{cx}" cy="{cy}" r="{R}" fill="#A8390A"/><g clip-path="url(#gc)">{b}</g><circle cx="{cx}" cy="{cy}" r="{R}" fill="url(#shade)"/><circle cx="{cx}" cy="{cy}" r="{R}" fill="url(#hl)"/>{crown(cx,cy-126,op)}'
    if glow>0:
        mx=sum(p[0] for p in lit)/len(lit); my=sum(p[1] for p in lit)/len(lit); k=1+grow*22
        s+=f'<path transform="translate({mx} {my}) scale({k}) translate({-mx} {-my})" d="{P(lit)}" fill="#fff" stroke="#fff" stroke-width="7" stroke-linejoin="round" opacity="{glow}"/>'
    return s+'</g>'
svg=lambda b:f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><defs>{DEFS}</defs>{b}</svg>'
open('logo.svg','w').write(svg(frame())); open('logo-front.svg','w').write(svg(frame(bg=False)))
json.dump([svg(frame(i/60)) for i in range(180)],open('frames.json','w'))
h='<body style="margin:0;background:#eceef3">'+''.join(f'<img src="logo.svg" style="position:absolute;left:{x}px;top:{y}px;width:{w}px;border-radius:23%">' for x,y,w in((30,30,440),(510,40,150),(510,220,96),(510,350,56),(600,356,40)))
open('f.html','w').write(h)
