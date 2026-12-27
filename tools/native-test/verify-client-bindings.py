#!/usr/bin/env python3
"""Compare actual Mojang client references with selected LWJGL classes and optional SDL ELF."""
import argparse,zipfile,struct,subprocess,re,pathlib
def parse(b):
 u2=lambda i:struct.unpack_from('>H',b,i)[0]
 cp=[None]*u2(8); i=10;k=1
 while k<len(cp):
  t=b[i];i+=1
  if t==1:
   l=u2(i);i+=2;cp[k]=(t,b[i:i+l].decode('utf8','replace'));i+=l
  elif t in (3,4):i+=4
  elif t in (5,6):i+=8;k+=1
  elif t in (7,8,16,19,20):cp[k]=(t,u2(i));i+=2
  elif t in (9,10,11,12,17,18):cp[k]=(t,u2(i),u2(i+2));i+=4
  elif t==15:i+=3
  else:raise ValueError(t)
  k+=1
 def cls(c):return cp[cp[c][1]][1] if c else None
 name=cls(u2(i+2)); parent=cls(u2(i+4));ni=u2(i+6);i+=8
 parents=[parent]+[cls(u2(i+2*j)) for j in range(ni)];i+=2*ni
 def entries():
  nonlocal i
  n=u2(i);i+=2;out=set()
  for _ in range(n):
   out.add((cp[u2(i+2)][1],cp[u2(i+4)][1]))
   a=u2(i+6);i+=8
   for _ in range(a):l=struct.unpack_from('>I',b,i+2)[0];i+=6+l
  return out
 fields=entries();methods=entries()
 refs=[]
 for x in cp:
  if x and x[0] in (9,10,11):
   c=cls(x[1]); nt=cp[x[2]]; m=cp[nt[1]][1];d=cp[nt[2]][1]
   if c.startswith('org/lwjgl/'):refs.append((x[0],c,m,d))
 return name,parents,fields,methods,refs
p=argparse.ArgumentParser();p.add_argument('client');p.add_argument('jar_directory');p.add_argument('--sdl');args=p.parse_args()
defs={}
for jar in pathlib.Path(args.jar_directory).glob('*.jar'):
 if 'lwjglx' in jar.name:continue
 with zipfile.ZipFile(jar) as z:
  for n in z.namelist():
   if n.startswith('org/lwjgl/') and n.endswith('.class'):
    c,parents,fields,methods,_=parse(z.read(n));defs[c]=(parents,fields,methods)
def has(t,c,m,d,visited=None):
 if visited is None:visited=set()
 if c in ("java/lang/Enum","java/lang/Object") and (m,d) in {("name","()Ljava/lang/String;"),("toString","()Ljava/lang/String;"),("ordinal","()I"),("hashCode","()I"),("equals","(Ljava/lang/Object;)Z")}:return True
 if c not in defs or c in visited:return False
 visited.add(c); parents,fields,methods=defs[c]
 return (m,d) in (fields if t==9 else methods) or any(has(t,p,m,d,visited) for p in parents if p)
required=set()
with zipfile.ZipFile(args.client) as z:
 for n in z.namelist():
  if n.endswith('.class'):
   b=z.read(n)
   if b'org/lwjgl/' in b: required.update(parse(b)[4])
missing=[r for r in sorted(required) if not has(*r)]
print(f'LWJGL references: {len(required)}, missing: {len(missing)}')
for r in missing[:60]:print(' ',r)
if args.sdl:
 exports=set(re.findall(r'\b(SDL_\w+)\b',subprocess.check_output(['readelf','-Ws',args.sdl],text=True)))
 required_sdl={m for t,c,m,d in required if c.startswith('org/lwjgl/sdl/') and m.startswith('SDL_') and t != 9}
 print(f'SDL direct references: {len(required_sdl)}, missing: {sorted(required_sdl-exports)}')
