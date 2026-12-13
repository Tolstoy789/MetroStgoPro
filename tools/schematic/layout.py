"""Propone las posiciones del mapa esquemático (tramos a 45°/90°) de MetroStgo Pro.

Uso: python3 layout.py data/metro-pack.json salida.json [ojo_de_pez=0.8] [peso_geo=0.25] [unidad=0.9]
Necesita numpy y scipy. Escribe {id: [sx, sy]} normalizado a 0..1 (mismo marco que gx/gy).

Método: cada tramo toma la dirección a 45°/90° más cercana a la geográfica (sin repetir
dirección en una misma estación) y un ajuste por mínimos cuadrados acomoda las estaciones con
largos parejos, cerca de su lugar real. El centro y algunos ejes están fijados a mano en PIN
(unidades de tramo, Los Héroes = 0,0): para corregir el dibujo, edita PIN y vuelve a correrlo.
Después copia sx/sy a data/metro-pack.json y a MetroStationsCatalog.kt (schematic = ...).
"""
import json, math, sys
import numpy as np
from scipy.sparse import lil_matrix
from scipy.optimize import lsq_linear
d=json.load(open(sys.argv[1]))
S={s['id']:s for s in d['stations']}
ids=list(S); idx={k:i for i,k in enumerate(ids)}; N=len(ids)
W,H=1000,1350
G=np.array([[S[k]['gx']*W,S[k]['gy']*H] for k in ids])
FISH=float(sys.argv[3]) if len(sys.argv)>3 else 1.0
C=G[[i for i,k in enumerate(ids) if k=='baquedano'][0]]*0+np.array([0.5*W,0.33*H])
v=G-C; r=np.linalg.norm(v,axis=1,keepdims=True)+1e-9; R=r.max()
G=C+v/r*(R*(r/R)**FISH)
edges={}
for l in d['lines']:
    st=l['stations']
    for a,b in zip(st,st[1:]):
        key=(a,b) if (b,a) not in edges else (b,a)
        edges.setdefault(key,[]).append(l['id'])
E=list(edges)
geolen=[np.linalg.norm(G[idx[b]]-G[idx[a]]) for a,b in E]
L=float(np.median(geolen)); print('median geo len',L, 'edges',len(E))
DIRS=[np.array([math.cos(k*math.pi/4),math.sin(k*math.pi/4)]) for k in range(8)]
def ranked(v):
    ang=math.atan2(v[1],v[0])
    return sorted(range(8),key=lambda k:abs((ang-k*math.pi/4+math.pi)%(2*math.pi)-math.pi))
def assign(P):
    dirs={}
    for e in E:
        a,b=e; dirs[e]=ranked(P[idx[b]]-P[idx[a]])
    choice={e:0 for e in E}
    for _ in range(20):
        changed=False
        for n in ids:
            inc=[]
            for e in E:
                if e[0]==n: inc.append((e,0))
                elif e[1]==n: inc.append((e,4))
            used={}
            for e,flip in inc:
                k=(dirs[e][choice[e]]+flip)%8
                if k in used:
                    # reassign the one with larger rank change cost
                    other=used[k]
                    victim=e if choice[e]<=choice[other] else other
                    if choice[victim]<3:
                        choice[victim]+=1; changed=True
                else: used[k]=e
        if not changed: break
    out={e:dirs[e][choice[e]] for e in E}
    for e in E:
        if e[0] in PINXY and e[1] in PINXY:
            out[e]=ranked(PINXY[e[1]]-PINXY[e[0]])[0]
    return out
    return {e:dirs[e][choice[e]] for e in E}
WGEO=float(sys.argv[4]) if len(sys.argv)>4 else 0.25
def solve(dirk, wdir=8.0, wgeo=None, wlen=1.0):
    wgeo=WGEO if wgeo is None else wgeo
    nv=2*N+len(E)
    rows=2*len(E)+2*N+len(E)+2*len(PINXY)
    A=lil_matrix((rows,nv)); b=np.zeros(rows); r=0
    for j,e in enumerate(E):
        a,c=idx[e[0]],idx[e[1]]; u=DIRS[dirk[e]]
        for dim in range(2):
            A[r,2*c+dim]=wdir; A[r,2*a+dim]=-wdir; A[r,2*N+j]=-wdir*u[dim]; r+=1
    for i in range(N):
        for dim in range(2):
            A[r,2*i+dim]=wgeo; b[r]=wgeo*G[i,dim]; r+=1
    pass
    for j in range(len(E)):
        A[r,2*N+j]=wlen; b[r]=wlen*L; r+=1
    for k,v in PINXY.items():
        for dim in range(2):
            A[r,2*idx[k]+dim]=100.0; b[r]=100.0*v[dim]; r+=1
    lb=np.full(nv,-np.inf); ub=np.full(nv,np.inf); lb[2*N:]=0.6*L
    res=lsq_linear(A.tocsr(),b,bounds=(lb,ub),lsmr_tol='auto',max_iter=5000)
    x=res.x; return x[:2*N].reshape(N,2)
PIN={'los-heroes':(0,0),'la-moneda':(1,0),'universidad-de-chile':(2,0),'santa-lucia':(3,0),'universidad-catolica':(4,0),'baquedano':(5,0),
'republica':(-1,0),
'santa-ana':(0,-2),'cumming':(-1,-2),'plaza-de-armas':(2,-2),'bellas-artes':(3,-2),
'puente-cal-y-canto':(1,-3),'patronato':(1,-4),'cerro-blanco':(1,-5),'cementerios':(1,-6),'einstein':(1,-7),'hospitales':(0,-4),
'toesca':(0,1),'parque-o-higgins':(0,2),
'parque-bustamante':(5,1),'santa-isabel':(5,2),'irarrazaval':(5,3),
'parque-almagro':(2,1.5),'matta':(2,3),'salvador':(6,0),'manuel-montt':(7,-1),'pedro-de-valdivia':(8,-2),'los-leones':(9,-3),'tobalaba':(10,-4),
'monsenor-eyzaguirre':(6,2),'nunoa':(9,2),'chile-espana':(10,2),'villa-frei':(11,2),'plaza-egana':(12,2),'fernando-castillo-velasco':(13,2),'cristobal-colon':(11,-3),'francisco-bilbao':(12,-2),'principe-de-gales':(12,-1),'simon-bolivar':(12,0.5),'los-orientales':(12,3),'grecia':(12,4),'los-presidentes':(12,5),'quilin':(12,6),'el-golf':(10.7,-4.7),'alcantara':(11.5,-4.7),'escuela-militar':(12.3,-4.7),'manquehue':(13.1,-4.7),'hernando-de-magallanes':(13.9,-4.7),'los-dominicos':(14.7,-4.7),'dorsal':(1,-8),'zapadores':(1,-9),'vespucio-norte':(1,-10),'las-torres':(11,7),'macul':(10,8),'ines-de-suarez':(9,-0.5),'nuble':(5,4),'estadio-nacional':(9,4)}
missing=[k for k in PIN if k not in idx]; print('missing',missing)
O=G[idx['los-heroes']].copy(); U=float(sys.argv[5]) if len(sys.argv)>5 else 0.9
PINXY={k:O+np.array(v)*U*L for k,v in PIN.items() if k in idx}
P=G.copy()
for k,v in PINXY.items(): P[idx[k]]=v
for rnd in range(4):
    dk=assign(P); P=solve(dk)
# metrics
bad=0
for e in E:
    v=P[idx[e[1]]]-P[idx[e[0]]]; ang=math.degrees(math.atan2(v[1],v[0]))%45
    if min(ang,45-ang)>3: bad+=1
from itertools import combinations
mind=min(np.linalg.norm(P[i]-P[j]) for i,j in combinations(range(N),2))
print('non-octilinear edges',bad,'min node dist',mind)
# crossings
def cross(p1,p2,p3,p4):
    def o(a,b,c): return np.sign((b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0]))
    return o(p1,p2,p3)!=o(p1,p2,p4) and o(p3,p4,p1)!=o(p3,p4,p2)
cr=0
for e,f in combinations(E,2):
    if set(e)&set(f): continue
    if cross(P[idx[e[0]]],P[idx[e[1]]],P[idx[f[0]]],P[idx[f[1]]]): cr+=1
print('crossings',cr)
xs,ys=P[:,0],P[:,1]
w,h=xs.max()-xs.min(),ys.max()-ys.min()
sc=min(0.92*W/w,0.92*H/h); ox=(W-w*sc)/2; oy=(H-h*sc)/2
out={k:[round(float((P[i,0]-xs.min())*sc+ox)/W,4),round(float((P[i,1]-ys.min())*sc+oy)/H,4)] for i,k in enumerate(ids)}
json.dump(out,open(sys.argv[2],'w'),indent=1)
