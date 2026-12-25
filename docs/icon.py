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
CX,CY,RX,RY=54,64,17,19
body=superellipse(CX,CY,RX,RY,2.35)
P=8.6; tiles=''
for i in range(-3,4):
    for j in range(-4,5):
        if (i+j)%2==0: tiles+=rrect(CX+i*P,CY+j*P,P-0.75,2.6)
def leaf(bx,by,tx,ty,w,bend=0):  # full leaf; a round-joined outline of the same colour softens its tip
    dx,dy=tx-bx,ty-by; L=math.hypot(dx,dy); nx,ny=-dy/L,dx/L; mx,my=bx+dx*.5+nx*bend,by+dy*.5+ny*bend
    return 'M%.2f,%.2fQ%.2f,%.2f %.2f,%.2fQ%.2f,%.2f %.2f,%.2fZ'%(bx,by,mx+nx*w,my+ny*w,tx,ty,mx-nx*w,my-ny*w,bx,by)
back=leaf(54,47.5,37.5,33.5,5.5,3.5)+leaf(54,47.5,70.5,33.5,5.5,-3.5)
mid=leaf(54,47.5,45.3,26.5,5.8,1.5)+leaf(54,47.5,62.7,26.5,5.8,-1.5)
front=leaf(54,48.5,54,22.5,7)
GREENS=('#1FA971','#3FD493','#9BF5C4')
SKIN=(('0','#FFE36B'),('0.5','#FFA928'),('1','#FF5B3E'))
GROOVE=(('0','#F08A12'),('1','#B92C22'))
GROUND=(('0','#17614A'),('1','#04211C'))
SOFT=1.6
if __name__=='__main__':
    import sys
    stops=lambda g:''.join(f'<stop offset="{o}" stop-color="{c}"/>' for o,c in g)
    lin=lambda i,g:f'<linearGradient id="{i}" gradientUnits="userSpaceOnUse" x1="54" y1="{CY-RY}" x2="54" y2="{CY+RY}">{stops(g)}</linearGradient>'
    leaves=''.join(f'<path d="{d}" fill="{c}" stroke="{c}" stroke-width="{SOFT}" stroke-linejoin="round"/>' for d,c in zip((back,mid,front),GREENS))
    fruit=f'{leaves}<path d="{body}" fill="url(#g)"/><g clip-path="url(#c)"><path d="{tiles}" fill="url(#t)"/></g>'
    defs=f'<defs><radialGradient id="b" gradientUnits="userSpaceOnUse" cx="54" cy="46" r="62">{stops(GROUND)}</radialGradient>{lin("g",GROOVE)}{lin("t",SKIN)}<clipPath id="c"><path d="{body}"/></clipPath></defs>'
    S=sys.argv[1]
    for n,w,rr in (('logo',512,20),('small',48,20),('circle',192,36)): open(f'{S}/{n}.svg','w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="{w}" height="{w}">{defs}<rect x="18" y="18" width="72" height="72" rx="{rr}" fill="url(#b)"/>{fruit}</svg>')
    a='xmlns:android="http://schemas.android.com/apk/res/android"'
    items=lambda g:''.join(f'<item android:offset="{o}" android:color="{c}" />' for o,c in g)
    fill=lambda kind,g:f'<aapt:attr name="android:fillColor"><gradient {kind}>{items(g)}</gradient></aapt:attr>'
    down=f'android:type="linear" android:startX="54" android:startY="{CY-RY}" android:endX="54" android:endY="{CY+RY}"'
    head=f'<vector {a} xmlns:aapt="http://schemas.android.com/aapt" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
    path=lambda d,c:f'    <path android:fillColor="{c}" android:pathData="{d}" />\n'
    soft=lambda d,c:f'    <path android:fillColor="{c}" android:strokeColor="{c}" android:strokeWidth="{SOFT}" android:strokeLineJoin="round" android:pathData="{d}" />\n'
    clip=f'    <group>\n        <clip-path android:pathData="{body}" />\n    '
    R=str(pathlib.Path(__file__).resolve().parent.parent/'app/src/main/res/drawable')+'/'
    open(R+'ic_fruit.xml','w').write(head+''.join(map(soft,(back,mid,front),GREENS))+f'    <path android:pathData="{body}">{fill(down,GROOVE)}</path>\n'+clip+f'    <path android:pathData="{tiles}">{fill(down,SKIN)}</path>\n    </group>\n</vector>\n')
    open(R+'ic_fruit_mono.xml','w').write(head+soft(back+mid+front,'#FFFFFF')+clip+path(tiles,'#FFFFFF')+'    </group>\n</vector>\n')
    open(R+'ic_back.xml','w').write(head+f'    <path android:pathData="M0,0h108v108h-108z">{fill('android:type="radial" android:centerX="54" android:centerY="46" android:gradientRadius="62"',GROUND)}</path>\n</vector>\n')
    open(R+'../mipmap-anydpi/ic_launcher.xml','w').write(f'<adaptive-icon {a}>\n    <background android:drawable="@drawable/ic_back" />\n    <foreground android:drawable="@drawable/ic_fruit" />\n    <monochrome android:drawable="@drawable/ic_fruit_mono" />\n</adaptive-icon>\n')
