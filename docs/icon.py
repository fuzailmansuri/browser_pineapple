"""Draws the logo and the app icon: python3 docs/icon.py <folder for the SVGs>. Writes the Android drawables into app/src/main/res."""
import math, pathlib
def rrect(cx,cy,h,r):  # diamond with rounded corners, half-diagonal h
    pts=[(cx,cy-h),(cx+h,cy),(cx,cy+h),(cx-h,cy)]; d=''
    for i,(x,y) in enumerate(pts):
        px,py=pts[i-1]; nx,ny=pts[(i+1)%4]; L=h*math.sqrt(2)
        a=(x+(px-x)*r/L,y+(py-y)*r/L); b=(x+(nx-x)*r/L,y+(ny-y)*r/L)
        d+=('M' if i==0 else 'L')+'%.2f,%.2f'%a+'Q%.2f,%.2f %.2f,%.2f'%(x,y,*b)
    return d+'Z'
def superellipse(cx,cy,rx,ry,n=2.5,k=72):
    p=[]
    for i in range(k):
        t=2*math.pi*i/k; c,s=math.cos(t),math.sin(t)
        p.append('%.2f,%.2f'%(cx+rx*abs(c)**(2/n)*(1 if c>=0 else -1),cy+ry*abs(s)**(2/n)*(1 if s>=0 else -1)))
    return 'M'+'L'.join(p)+'Z'
CX,CY,RX,RY=54,63.5,17.5,20.5
body=superellipse(CX,CY,RX,RY)
P=7.0; tiles=''
for i in range(-4,5):
    for j in range(-4,5):
        if (i+j)%2==0: tiles+=rrect(CX+i*P,CY+j*P,P-0.95,2.0)
def leaf(bx,by,tx,ty,w):  # pointed leaf from base to tip
    dx,dy=tx-bx,ty-by; L=math.hypot(dx,dy); nx,ny=-dy/L*w,dx/L*w; mx,my=bx+dx*.42,by+dy*.42
    return 'M%.2f,%.2fQ%.2f,%.2f %.2f,%.2fQ%.2f,%.2f %.2f,%.2fZ'%(bx,by,mx+nx,my+ny,tx,ty,mx-nx,my-ny,bx,by)
back=leaf(54,46,38.5,31,6)+leaf(54,46,69.5,31,6)
mid=leaf(54,46,45.5,24.5,6)+leaf(54,46,62.5,24.5,6)
front=leaf(54,46.5,54,20.5,6.5)
if __name__=='__main__':
    import sys
    svg=f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="VB" width="W" height="W"><defs><linearGradient id="b" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#FFE9A3"/><stop offset="1" stop-color="#FFC22E"/></linearGradient><linearGradient id="t" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FF9F1C"/><stop offset="1" stop-color="#E4572E"/></linearGradient><clipPath id="c"><path d="{body}"/></clipPath></defs>BG<path d="{back}" fill="#1B7A52"/><path d="{mid}" fill="#239A67"/><path d="{front}" fill="#35BF83"/><g clip-path="url(#c)"><path d="{tiles}" fill="url(#t)"/></g></svg>'''
    S=sys.argv[1]
    bg='<rect x="18" y="18" width="72" height="72" rx="RR" fill="url(#b)"/>'
    for n,w,rr in(('logo',512,20),('small',48,20),('circle',192,36)): open(f'{S}/{n}.svg','w').write(svg.replace('VB','18 18 72 72').replace('"W"',f'"{w}"').replace('BG',bg.replace('RR',str(rr))))
    a='xmlns:android="http://schemas.android.com/apk/res/android"'
    grad='<aapt:attr name="android:fillColor"><gradient android:type="linear" android:startX="%s" android:startY="%s" android:endX="%s" android:endY="%s" android:startColor="%s" android:endColor="%s" /></aapt:attr>'
    head=f'<vector {a} xmlns:aapt="http://schemas.android.com/aapt" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
    path=lambda d,c:f'    <path android:fillColor="{c}" android:pathData="{d}" />\n'
    R=str(pathlib.Path(__file__).resolve().parent.parent/'app/src/main/res/drawable')+'/'
    fg=head+path(back,'#1B7A52')+path(mid,'#239A67')+path(front,'#35BF83')+f'    <group>\n        <clip-path android:pathData="{body}" />\n        <path android:pathData="{tiles}">'+grad%(54,43,54,84,'#FF9F1C','#E4572E')+'</path>\n    </group>\n</vector>\n'
    open(R+'ic_fruit.xml','w').write(fg)
    open(R+'ic_fruit_mono.xml','w').write(head+path(back+mid+front,'#FFFFFF')+f'    <group>\n        <clip-path android:pathData="{body}" />\n    '+path(tiles,'#FFFFFF')+'    </group>\n</vector>\n')
    open(R+'ic_back.xml','w').write(head+'    <path android:pathData="M0,0h108v108h-108z">'+grad%(18,18,90,90,'#FFE9A3','#FFC22E')+'</path>\n</vector>\n')
    open(R+'../mipmap-anydpi/ic_launcher.xml','w').write(f'<adaptive-icon {a}>\n    <background android:drawable="@drawable/ic_back" />\n    <foreground android:drawable="@drawable/ic_fruit" />\n    <monochrome android:drawable="@drawable/ic_fruit_mono" />\n</adaptive-icon>\n')
