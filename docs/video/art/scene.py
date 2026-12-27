"""Draws the evening hills shown in the player and on the page, and puts them where the test pictures have a flat color."""
import sys, numpy as np
from PIL import Image
P=sys.argv[1]; O=sys.argv[2]
def hills(w,h,seed=4):
    r=np.random.default_rng(seed); y,x=np.mgrid[0:h,0:w].astype(np.float32); u,v=x/w,y/h
    c=lambda s:np.array([int(s[i:i+2],16) for i in(0,2,4)],np.float32)
    stops=[(0,c('2b2a63')),(.28,c('7b4a94')),(.46,c('e8708a')),(.60,c('ffb36b')),(.75,c('ffe2a0'))]
    im=np.stack([np.interp(v,[s[0] for s in stops],[s[1][k] for s in stops]) for k in range(3)],-1)
    a=w/h; d=np.hypot((u-.68)*a,v-.52); im+=np.exp(-(d/.22)**2)[...,None]*c('ffd9a0')*.45; k=np.clip((.062-d)*h/2,0,1)[...,None]; im=im*(1-k)+c('fff3d4')*k
    for i,(col,base,amp) in enumerate([('b0628f',.60,.09),('7d4584',.67,.10),('4d3170',.76,.11),('2a2050',.86,.10),('140f2c',.95,.07)]):
        line=np.full(w,base,np.float32)
        for o in range(1,7): f=1.3*1.9**o*(1+.2*i); line-=amp*.62**o*np.abs(np.sin(np.arange(w)/w*f*np.pi+r.uniform(0,9)))
        k=np.clip((v-line)*h/1.5,0,1)[...,None]; m=c(col)*(1+.25*np.clip(1-(v-line)*7,0,1))[...,None]; im=im*(1-k)+m*k
    return np.clip(im,0,255)
def swap(name,flat,tol=16):
    p=np.asarray(Image.open(f'{P}/{name}.png').convert('RGB')).astype(np.float32); f=np.array(flat,np.float32)
    s=(p*f).sum(-1)/(f*f).sum(); near=np.abs(p-f*s[...,None]).max(-1); k=np.clip((tol-near)/8,0,1)*np.clip((s-.04)/.08,0,1)*(s<1.12)
    return p,s,k
for n in ('player','player-quality','player-download'):
    im=Image.open(f'{P}/{n}.png').convert('RGB'); flat=im.getpixel((200,300)); print(n,flat)
    p,s,k=swap(n,flat,9); g=hills(p.shape[1],p.shape[0]); q=p*(1-k[...,None])+g*np.minimum(s,1)[...,None]*k[...,None]
    Image.fromarray(q.astype('uint8')).save(f'{O}/{n}.png')
im=Image.open(f'{P}/page.png').convert('RGB'); flat=im.getpixel((400,400)); print('page',flat)
p=np.asarray(im).astype(np.float32); k=np.clip((6-np.abs(p-np.array(flat)).max(-1))/3,0,1); ys,xs=np.where(k>.9); band=ys[(ys<620)]; y0,y1=band.min(),band.max()+1; xx=xs[ys<620]; x0,x1=xx.min(),xx.max()+1
g=hills(x1-x0,y1-y0); q=p.copy(); kk=k[y0:y1,x0:x1,None]; q[y0:y1,x0:x1]=q[y0:y1,x0:x1]*(1-kk)+g*kk; Image.fromarray(q.astype('uint8')).save(f'{O}/page.png')
