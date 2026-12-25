from PIL import Image,ImageDraw,ImageFont
a=Image.open('s/player.png').convert('RGB'); d=ImageDraw.Draw(a)
o=Image.new('RGBA',a.size); p=a.load(); q=o.load(); W,H=a.size
for y in range(H):
    b=p[8,y]; al=int(255*(1-b[2]/68))
    for x in range(W):
        c=p[x,y]; t= 120<x<580 and 24<y<62
        q[x,y]=(0,0,0,al) if t or max(abs(c[i]-b[i]) for i in range(3))<6 else c+(255,)
ImageDraw.Draw(o).text((128,27),'PINEAPPLE',font=ImageFont.truetype('/usr/share/fonts/opentype/inter/Inter-Medium.otf',32),fill='white'); o.save('s/player-ui.png')
