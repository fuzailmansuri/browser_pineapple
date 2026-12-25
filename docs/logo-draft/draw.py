import math
P=lambda pts:'M'+'L'.join(f'{x:.2f},{y:.2f}' for x,y in pts)+'Z'
def mix(a,b,t): t=max(0,min(1,t)); return '#'+''.join(f'{round(int(a[i:i+2],16)*(1-t)+int(b[i:i+2],16)*t):02x}' for i in(1,3,5))
def leaf(cx,cy,ang,L,W,fill,curl=0):
    # base at cx,cy, pointing up then turned
    a=math.radians(ang); f=lambda x,y:(cx+x*math.cos(a)-y*math.sin(a),cy+x*math.sin(a)+y*math.cos(a))
    p=[f(-W*.45,0),f(-W*.75,-L*.45),f(curl,-L),f(W*.75,-L*.45),f(W*.45,0)]
    q=lambda i:f'{p[i][0]:.1f},{p[i][1]:.1f}'
    return f'<path d="M{q(0)}Q{q(1)} {q(2)}Q{q(3)} {q(4)}Z" fill="{fill}"/>'
G='''<linearGradient id="g1" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#7CF0B0"/><stop offset="1" stop-color="#12A06B"/></linearGradient><linearGradient id="g2" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#2CCB8A"/><stop offset="1" stop-color="#0A7A55"/></linearGradient><linearGradient id="g3" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#15A873"/><stop offset="1" stop-color="#06614A"/></linearGradient>'''
def crown(cx,cy,s=1):
    return ''.join(leaf(cx,cy,a,L*s,W*s,f'url(#{g})',c*s) for a,L,W,g,c in((-58,118,50,'g3',-10),(58,118,50,'g3',10),(-31,142,56,'g2',-6),(31,142,56,'g2',6),(0,160,64,'g1',0)))
# 1 the web as a fruit: a globe whose grid is a pineapple's
def globe(cx,cy,R,n=9,tilt=.32,spin=.0,pad=.09,lit=(0,0)):
    o=f'<circle cx="{cx}" cy="{cy}" r="{R}" fill="url(#core)"/>'
    st=math.pi/n; tiles=[]
    def pt(u,v):
        lon=(u+v)*st+spin; lat=2*math.atan(math.exp((v-u)*st*1.0))-math.pi/2
        x,y,z=math.cos(lat)*math.sin(lon),math.sin(lat),math.cos(lat)*math.cos(lon)
        return x,y*math.cos(tilt)-z*math.sin(tilt)*-1*0+ -z*math.sin(tilt),y*math.sin(tilt)+z*math.cos(tilt)
    for i in range(-14,15):
        for j in range(-14,15):
            c=pt(i,j)
            if abs((i+j))>n or c[2]<.02 : continue
            e=.5-pad; ring=[]
            for a,b in((-e,-e),(e,-e),(e,e),(-e,e)):
                n2={(-e,-e):(1,0),(e,-e):(0,1),(e,e):(-1,0),(-e,e):(0,-1)}[(a,b)]
                for k in range(8): ring.append(pt(i+a+n2[0]*2*e*k/8,j+b+n2[1]*2*e*k/8))
            if min(r[2] for r in ring)<-.0: ring=[(x/max(1e-6,math.hypot(x,y)),y/max(1e-6,math.hypot(x,y)),0) if z<0 else(x,y,z) for x,y,z in ring]
            pts=[(cx+R*.985*x,cy-R*.985*y) for x,y,z in ring]
            l=max(0,c[0]*-.42+c[1]*.6+c[2]*.62)
            col=mix('#F0620F','#FFE05A',l**1.1)
            if (i,j)==lit: col='#ffffff'
            tiles.append(f'<path d="{P(pts)}" fill="{col}" stroke="{col}" stroke-width="{R*.035}" stroke-linejoin="round"/>')
    return o+f'<clipPath id="gc"><circle cx="{cx}" cy="{cy}" r="{R}"/></clipPath><g clip-path="url(#gc)">{"".join(tiles)}</g>'
def icon(k):
    if k==1: return f'''<rect width="512" height="512" fill="url(#b1)"/>{crown(256,196,.98)}{globe(256,310,142)}''','<radialGradient id="b1" cx=".5" cy=".35" r=".85"><stop stop-color="#1B3F8F"/><stop offset="1" stop-color="#0A1238"/></radialGradient><radialGradient id="core"><stop stop-color="#C2470A"/><stop offset="1" stop-color="#8E2C08"/></radialGradient>'
    if k==2:
        d=''.join(f'<path d="M{x-200},{440}L{x+100},{140}M{x-200},{140}L{x+100},{440}" stroke="#E98A0A" stroke-opacity=".55" stroke-width="9"/>' for x in range(60,640,68))
        return f'''<rect width="512" height="512" fill="url(#b2)"/>{crown(256,206,.95)}<rect x="104" y="186" width="304" height="252" rx="74" fill="url(#bd)"/><clipPath id="wc"><rect x="104" y="186" width="304" height="252" rx="74"/></clipPath><g clip-path="url(#wc)">{d}<rect x="104" y="186" width="304" height="252" rx="74" fill="url(#sh)"/></g><rect x="136" y="280" width="240" height="66" rx="33" fill="#fff"/><circle cx="170" cy="312" r="12" fill="none" stroke="#12A06B" stroke-width="8"/><path d="M179,321l9,9" stroke="#12A06B" stroke-width="8" stroke-linecap="round"/><rect x="204" y="306" width="96" height="14" rx="7" fill="#d9dbe3"/>''','<linearGradient id="b2" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#ffffff"/><stop offset="1" stop-color="#FFEFC2"/></linearGradient><linearGradient id="bd" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#FFD94A"/><stop offset="1" stop-color="#FF9A1F"/></linearGradient><linearGradient id="sh" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#fff" stop-opacity=".25"/><stop offset=".4" stop-color="#fff" stop-opacity="0"/></linearGradient>'
    # 3 compass: green points the way, gold is the fruit
    ticks=''.join(f'<rect x="253" y="66" width="6" height="{24 if a%90==0 else 14}" rx="3" fill="#fff" fill-opacity="{1 if a%90==0 else .55}" transform="rotate({a} 256 256)"/>' for a in range(0,360,15))
    gr=''.join(f'<path d="M{x-120},{420}L{x+120},{230}M{x-120},{230}L{x+120},{420}" stroke="#D96A05" stroke-opacity=".6" stroke-width="7"/>' for x in range(96,420,40))
    nd=f'<g transform="rotate(38 256 256)"><path d="M196,256Q196,330 256,424Q316,330 316,256Z" fill="url(#gd)"/><clipPath id="nc"><path d="M196,256Q196,330 256,424Q316,330 316,256Z"/></clipPath><g clip-path="url(#nc)">{gr}</g>{crown(256,262,1.06)}</g>'
    return f'<rect width="512" height="512" fill="url(#b3)"/><circle cx="256" cy="256" r="206" fill="#fff" fill-opacity=".13"/>{ticks}{nd}','<linearGradient id="b3" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#2F7BFF"/><stop offset="1" stop-color="#1231B8"/></linearGradient><linearGradient id="gd" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#FFE25A"/><stop offset="1" stop-color="#FF8A12"/></linearGradient>'
if __name__=='__main__':
    h='<body style="margin:0;background:#eceef3;width:1320px;height:620px;font:600 24px Inter">'
    for k in(1,2,3):
        b,d=icon(k); open(f'{k}.svg','w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><defs>{G}{d}</defs>{b}</svg>')
        x=30+(k-1)*430
        for s,dx,dy in((400,0,30),(110,60,460),(56,230,487)): h+=f'<img src="{k}.svg" style="position:absolute;left:{x+dx}px;top:{dy}px;width:{s}px;border-radius:23%">'
        h+=f'<div style="position:absolute;left:{x+330}px;top:500px;color:#555">{k}</div>'
    open('s.html','w').write(h)
