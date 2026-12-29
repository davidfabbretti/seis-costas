"""Genera docs/diseno/lamina.svg: propuesta visual original de Seis Costas."""
import math, random
random.seed(6)
R=100; CX,CY=600,560
RES={'junco':('#7FA650','#5B7F36'),'coral':('#E0705A','#B34E3D'),'sal':('#E9E4D4','#B9B29B'),
     'alga':('#2FA38A','#1D7565'),'pizarra':('#8C94B8','#626A90'),'bajío':('#C9A66B','#9C7C47')}
PL={'Ámbar':'#FFB62E','Magenta':'#F0419B','Turquesa':'#35D6E6','Hueso':'#FFF6E0'}
o=[]
def a(s): o.append(s)
def pt(q,r): return CX+R*1.5*q, CY+R*math.sqrt(3)*(r+q/2)
def corners(x,y,k=1): return [(x+R*k*math.cos(math.radians(60*i)),y+R*k*math.sin(math.radians(60*i))) for i in range(6)]
def blob(x,y,k,ph):
    p=[]
    for i in range(24):
        t=2*math.pi*i/24
        w=k*R*(0.80+0.045*math.sin(3*t+ph)+0.035*math.sin(5*t+2*ph))
        p.append((x+w*math.cos(t),y+w*math.sin(t)))
    d=''
    for i in range(24):
        m=((p[i][0]+p[(i+1)%24][0])/2,(p[i][1]+p[(i+1)%24][1])/2)
        d+=(f'M{m[0]:.1f},{m[1]:.1f}' if i==0 else '')
        n=(i+1)%24; m2=((p[n][0]+p[(n+1)%24][0])/2,(p[n][1]+p[(n+1)%24][1])/2)
        d+=f'Q{p[n][0]:.1f},{p[n][1]:.1f} {m2[0]:.1f},{m2[1]:.1f}'
    return d+'Z'
def sym(n,x,y,s=1,c='#12303D'):
    g=f'<g transform="translate({x:.1f},{y:.1f}) scale({s})" fill="none" stroke="{c}" stroke-width="4" stroke-linecap="round" stroke-linejoin="round">'
    g+={'junco':'<path d="M-10,16Q-8,-4 -14,-16M0,16V-20M10,16Q8,-2 15,-13"/><path d="M0,-20v9M-14,-16l2,8M15,-13l-3,8" stroke-width="8"/>',
        'coral':'<path d="M0,18V-2M0,8L-13,-4V-14M0,0L12,-9V-18M-13,-4L-20,-8M0,-2V-18"/>',
        'sal':'<path d="M-16,12L-6,-6L4,12ZM0,4L8,-14L19,12H4"/>',
        'alga':'<path d="M-9,18Q-19,8 -9,0T-9,-18M7,18Q-3,8 7,0T7,-18"/><circle cx="-1" cy="2" r="3"/><circle cx="16" cy="-6" r="3"/>',
        'pizarra':'<path d="M-18,10L-8,2H18L8,10ZM-14,-1L-4,-9H16M-8,-11L0,-17H13"/>',
        'bajío':'<path d="M-18,-6q9,-8 18,0t18,0M-18,7q9,-8 18,0t18,0"/>'}[n]
    a(g+'</g>')
def buoy(x,y,n,r=25):
    pips=6-abs(7-n); hot=pips==5; col='#FF5A3C' if hot else '#12303D'
    a(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="{r}" fill="#FFF9EA"/>')
    c=2*math.pi*(r+5); seg=c/5
    for i in range(pips):
        t0=-90+i*72+7; t1=t0+58
        p0=(x+(r+5)*math.cos(math.radians(t0)),y+(r+5)*math.sin(math.radians(t0)))
        p1=(x+(r+5)*math.cos(math.radians(t1)),y+(r+5)*math.sin(math.radians(t1)))
        a(f'<path d="M{p0[0]:.1f},{p0[1]:.1f}A{r+5},{r+5} 0 0 1 {p1[0]:.1f},{p1[1]:.1f}" fill="none" stroke="{col}" stroke-width="5"/>')
    a(f'<text x="{x:.1f}" y="{y+10:.1f}" text-anchor="middle" font-size="29" font-weight="800" fill="{col}">{n}</text>')
def emblem(k,x,y,c='#12303D',s=1):
    d=['M0,-6L6,5H-6Z','M-5,-5H5V5H-5Z','M0,-7L6,0L0,7L-6,0Z','M-6,0H6M0,-6V6'][k]
    a(f'<path transform="translate({x:.1f},{y:.1f}) scale({s})" d="{d}" fill="{c}" stroke="{c}" stroke-width="2.5"/>')
def refugio(x,y,k,s=1):
    c=list(PL.values())[k]
    a(f'<g transform="translate({x:.1f},{y:.1f}) scale({s})"><path d="M-19,12V6A19,19 0 0 1 19,6V12Z" fill="{c}" stroke="#0A1E28" stroke-width="4" stroke-linejoin="round"/></g>')
    emblem(k,x,y+1*s,s=s*.85)
def faro(x,y,k,s=1):
    c=list(PL.values())[k]
    a(f'<g transform="translate({x:.1f},{y:.1f}) scale({s})"><path d="M0,-27L46,-42V-12ZM0,-27L-46,-42V-12Z" fill="#FFF1A8" opacity=".55"/><path d="M-15,18L-8,-18H8L15,18Z" fill="{c}" stroke="#0A1E28" stroke-width="4" stroke-linejoin="round"/><rect x="-10" y="-34" width="20" height="16" rx="5" fill="#FFF1A8" stroke="#0A1E28" stroke-width="4"/></g>')
    emblem(k,x,y+4*s,s=s*.8)
def pasarela(p,q,k):
    c=list(PL.values())[k]; f=.2
    x1,y1=p[0]+(q[0]-p[0])*f,p[1]+(q[1]-p[1])*f; x2,y2=q[0]-(q[0]-p[0])*f,q[1]-(q[1]-p[1])*f
    a(f'<path d="M{x1:.1f},{y1:.1f}L{x2:.1f},{y2:.1f}" stroke="#0A1E28" stroke-width="19"/><path d="M{x1:.1f},{y1:.1f}L{x2:.1f},{y2:.1f}" stroke="{c}" stroke-width="13" stroke-dasharray="9 3"/>')
def bruma(x,y,s=1):
    a(f'<g transform="translate({x:.1f},{y:.1f}) scale({s})"><circle r="66" fill="#DCE8F2" opacity=".5"/><path d="M4,2C14,-8 -6,-20 -16,-6C-30,16 6,34 26,16C50,-8 22,-46 -10,-42C-44,-36 -52,8 -34,32" fill="none" stroke="#F7FBFF" stroke-width="9" stroke-linecap="round"/></g>')
def txt(x,y,s,z=24,w=500,c='#DCEBEE',an='start'): a(f'<text x="{x}" y="{y}" font-size="{z}" font-weight="{w}" fill="{c}" text-anchor="{an}">{s}</text>')

a('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1920 1080" font-family="Avenir Next, Nunito, sans-serif"><rect width="1920" height="1080" fill="#0B2A38"/>')
for i in range(9): a(f'<path d="{blob(CX,CY,5.6+i*.55,1.3)}" fill="none" stroke="#1B4A5C" stroke-width="2" opacity="{1-i*.1:.1f}"/>')
H=[(q,r) for q in range(-2,3) for r in range(-2,3) if abs(q+r)<=2]
def near(p,q): return (p[0]-q[0],p[1]-q[1]) in [(1,0),(-1,0),(0,1),(0,-1),(1,-1),(-1,1)]
while True:
    t=['junco']*4+['sal']*4+['alga']*4+['coral']*3+['pizarra']*3+['bajío']; random.shuffle(t)
    n=[2,12]+[v for v in(3,4,5,6,8,9,10,11) for _ in(0,1)]; random.shuffle(n)
    it=iter(n); N={h:(None if k=='bajío' else next(it)) for h,k in zip(H,t)}
    red=[h for h in H if N[h] in(6,8)]
    if not any(near(p,q) for p in red for q in red): break
for i,(h,k) in enumerate(zip(H,t)):
    x,y=pt(*h); f,d=RES[k]
    a('<polygon points="'+' '.join(f'{p[0]:.1f},{p[1]:.1f}' for p in corners(x,y))+'" fill="#113747" stroke="#3C7285" stroke-width="2.5" stroke-dasharray="3 7"/>')
    a(f'<path d="{blob(x,y,1,i)}" fill="{d}"/><path d="{blob(x,y,.88,i)}" fill="{f}"/>')
    for z in(.7,.52): a(f'<path d="{blob(x,y,z,i+.5)}" fill="none" stroke="{d}" stroke-width="2.5" opacity=".6"/>')
    if N[h]: sym(k,x,y-34,.95); buoy(x,y+22,N[h])
    else: bruma(x,y,.95)
# puertos en las posiciones del contrato (X9)
V=lambda p:(round(p[0]),round(p[1])); cnt={}
for h in H:
    c=corners(*pt(*h))
    for i in range(6):
        e=frozenset([V(c[i]),V(c[(i+1)%6])]); cnt.setdefault(e,[]).append((c[i],c[(i+1)%6]))
coast=[v[0] for v in cnt.values() if len(v)==1]
mid=lambda e:((e[0][0]+e[1][0])/2,(e[0][1]+e[1][1])/2)
coast.sort(key=lambda e:(math.degrees(math.atan2(mid(e)[0]-CX,-(mid(e)[1]-CY)))+.01)%360)
P=['junco','3','coral','3','sal','3','alga','3','pizarra']
for i,k in zip([0,4,7,10,13,17,20,23,27],P):
    e=coast[i]; m=mid(e); L=math.hypot(m[0]-CX,m[1]-CY); x,y=m[0]+(m[0]-CX)/L*42,m[1]+(m[1]-CY)/L*42
    for v in e: a(f'<path d="M{v[0]:.1f},{v[1]:.1f}L{x:.1f},{y:.1f}" stroke="#F3D9A0" stroke-width="4" stroke-dasharray="2 7" stroke-linecap="round"/>')
    a(f'<rect x="{x-27:.1f}" y="{y-20:.1f}" width="54" height="40" rx="20" fill="{RES[k][0] if k in RES else "#F3D9A0"}" stroke="#0A1E28" stroke-width="3"/>')
    if k in RES: sym(k,x,y,.72)
    else: txt(f'{x:.1f}',f'{y+8:.1f}','3:1',22,800,'#12303D','middle')
def C(q,r,i): return corners(*pt(q,r))[i]
for h,ed,k in [((0,-1),[(0,1),(1,2)],0),((1,0),[(1,2),(2,3)],1),((-1,1),[(3,4),(4,5)],2),((0,1),[(1,2),(2,3)],3)]:
    for e in ed: pasarela(C(*h,e[0]),C(*h,e[1]),k)
faro(*C(0,-1,0),0); refugio(*C(0,-1,2),0); refugio(*C(1,0,1),1); faro(*C(1,0,3),1)
refugio(*C(-1,1,3),2); faro(*C(-1,1,5),2); refugio(*C(0,1,1),3); refugio(*C(0,1,3),3)
# leyenda
X=1240
txt(X,125,'Seis Costas',72,800,'#FFF6E0'); txt(X,166,'Cuatro familias de fareros, un archipiélago y la bruma',24)
txt(X,240,'Recursos',28,700,'#FFB62E')
for i,k in enumerate(['junco','coral','sal','alga','pizarra']):
    x=X+50+i*122; a(f'<rect x="{x-46}" y="262" width="92" height="118" rx="16" fill="{RES[k][0]}"/>'); sym(k,x,312,1.3); txt(x,366,k.capitalize(),20,700,'#12303D','middle')
txt(X,452,'Piezas',28,700,'#FFB62E')
pasarela((X-10,515),(X+130,515),0); refugio(X+215,518,0,1.6); faro(X+375,528,0,1.45); bruma(X+545,515,.75)
for x,s in((60,'Pasarela'),(215,'Refugio'),(375,'Faro'),(545,'La Bruma')): txt(X+x,598,s,22,600,an='middle')
txt(X,682,'Familias',28,700,'#FFB62E')
for i,(k,c) in enumerate(PL.items()):
    x=X+45+i*160; a(f'<circle cx="{x}" cy="738" r="32" fill="{c}"/>'); emblem(i,x,738,s=2.2); txt(x,802,k,22,600,an='middle')
txt(X,886,'Boyas: más arcos, más probable',28,700,'#FFB62E')
a(f'<rect x="{X-4}" y="902" width="590" height="96" rx="20" fill="#7FC3C9"/>')
for i,n in enumerate([2,3,4,5,6]): buoy(X+45+i*122,950,n,30)
a('</svg>')
open('docs/diseno/lamina.svg','w',encoding='utf-8').write('\n'.join(o))
