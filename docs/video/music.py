import numpy as np,wave
R=44100;D=31;N=R*D;L=np.zeros(N);Rr=np.zeros(N);rng=np.random.default_rng(3)
def put(s,t,g=1,p=0):
    i=int(t*R); s=s[:max(0,N-i)]; L[i:i+len(s)]+=s*g*(1-max(0,p)); Rr[i:i+len(s)]+=s*g*(1+min(0,p))
T=lambda d:np.arange(int(d*R))/R
f=lambda m:440*2**((m-69)/12)
def kick(): t=T(.32); return np.sin(2*np.pi*(48*t+38*(1-np.exp(-t*32))/10))*np.exp(-t*11)
def noise(d,k,hp=True):
    n=rng.standard_normal(int(d*R)); n=np.diff(n,prepend=0) if hp else np.convolve(n,np.ones(12)/12,'same'); return n*np.exp(-T(d)*k)
def clap(): return noise(.2,24,False)+.4*noise(.2,30)
def pluck(m,d=.5): t=T(d); return sum(np.sin(2*np.pi*f(m)*h*t)*np.exp(-t*(6+5*h))/h for h in (1,2,3,4))
def bass(m,d): t=T(d); return np.tanh(1.6*np.sin(2*np.pi*f(m)*t)+.3*np.sin(4*np.pi*f(m)*t))*np.minimum(1,t*120)*np.exp(-t*3.5)
def pad(m,d): t=T(d); e=np.minimum(1,t*3)*np.minimum(1,(d-t)*3); return sum(np.sin(2*np.pi*f(m)*(1+x)*t+x*900) for x in(-.003,0,.004))*e/3
def whoosh(d=.6): n=rng.standard_normal(int(d*R)); n=np.convolve(n,np.ones(6)/6,'same'); return n*np.sin(np.pi*np.linspace(0,1,len(n)))**3
duck=np.ones(N); ch=[(53,60,65,69),(48,55,64,67),(50,57,62,65),(46,58,62,65)]
# tense opening: a pop for each ad
for i in range(8): put(pluck(61+(i*5)%7,.25),.35+i*.19,.22,(-1)**i*.5)
put(np.sin(2*np.pi*55*T(2.2))*T(2.2)/2.2,.2,.25); put(whoosh(.8),2.0,.5)
for b in range(int((D-2.5)/.5)):
    t=2.5+b*.5; full=t>=6 and t<29; quiet=23<=t<24.9; c=ch[int((t-2.5)//2)%4]
    if t<29 and not quiet:
        put(kick(),t,.8); i=int(t*R); r=T(.35); duck[i:i+len(r)]*=(.35+.65*np.minimum(1,r/.35))[:max(0,N-i)]
    if full and not quiet:
        if b%2: put(clap(),t,.28)
        put(noise(.05,70),t+.25,.13,.3); put(noise(.03,110),t+.125,.05,-.3)
        put(bass(c[0]-24+12,.24),t+.25,.32); put(bass(c[0]-12,.2),t+.375 if b%4==3 else t,.2)
m=np.zeros(N); L0,R0=L.copy(),Rr.copy(); L[:]=0;Rr[:]=0
t=2.5;k=0
while t<30.4:
    c=ch[k%4]
    for j,n in enumerate(c): put(pad(n,2.05),t,.10,(-.4,.4,-.2,.2)[j])
    for j in range(16):
        if t+j*.125<29 and (t>=6 or j%2==0) and (j*5)%16 not in(1,6,11): put(pluck(c[(j*3)%4]+12,.35),t+j*.125,.085,.5*np.sin(j))
    t+=2;k+=1
for Q in(L,Rr):
    for d,g in((.375,.28),(.75,.12)): s=int(d*R); Q[s:]+=Q[:-s].copy()*g
L=L*duck+L0;Rr=Rr*duck+R0
for s in(6,9,12,15,16.3,18,23,26.5): put(whoosh(.5),s-.3,.28)
for i in range(6): put(pluck(77+[0,3,5,7,10,12][i],.2),19.4+i*.25,.09)
put(whoosh(.9),24.85,.5); put(pluck(89,1),28,.12)
x=np.stack([L,Rr],1); e=np.ones(N); e[-R:]=np.linspace(1,0,R)**1.5; x=np.tanh(x*e[:,None]*1.1); x*=.89/abs(x).max()
w=wave.open('m.wav','wb'); w.setnchannels(2);w.setsampwidth(2);w.setframerate(R);w.writeframes((x*32767).astype('<i2').tobytes())
