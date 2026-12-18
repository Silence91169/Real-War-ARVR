import struct, json, io, math, sys, os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

def load_glb(path):
    b=open(path,'rb').read()
    magic, ver, length = struct.unpack_from('<4sII', b, 0)
    off=12; chunks=[]
    while off < length:
        clen, ctype = struct.unpack_from('<II', b, off); off+=8
        chunks.append((ctype, b[off:off+clen])); off+=clen
    j=json.loads(chunks[0][1]); binc=chunks[1][1]
    return j, binc

def accessor(j, binc, idx):
    a=j['accessors'][idx]; bv=j['bufferViews'][a['bufferView']]
    off=bv.get('byteOffset',0)+a.get('byteOffset',0)
    ct=a['componentType']; cnt=a['count']; typ=a['type']
    ncomp={'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4,'MAT4':16}[typ]
    dt={5120:'i1',5121:'u1',5122:'i2',5123:'u2',5125:'u4',5126:'f4'}[ct]
    arr=np.frombuffer(binc, dtype=dt, count=cnt*ncomp, offset=off).reshape(cnt, ncomp) if ncomp>1 else np.frombuffer(binc, dtype=dt, count=cnt, offset=off)
    return arr.astype(np.float64) if dt=='f4' else arr

def load_tex(j, binc, path, tex_index=0):
    img=j['images'][j['textures'][tex_index]['source']]
    if 'bufferView' in img:
        bv=j['bufferViews'][img['bufferView']]; data=binc[bv.get('byteOffset',0):bv.get('byteOffset',0)+bv['byteLength']]
        im=Image.open(io.BytesIO(data)).convert('RGBA')
    else:
        uri=img['uri']; im=Image.open(os.path.join(os.path.dirname(path), uri)).convert('RGBA')
    return im

def compose(j, binc, path, tex_img, rot_y=0.0, rot_x=0.0, tex_matrix=None):
    """Return lists of triangles: (v0,v1,v2, uv0,uv1,uv2, n0.., matIndex) in world coords (rotated)."""
    tris=[]
    mat_tint=(1,1,1)
    mats=j.get('materials',[])
    for mi,m in enumerate(mats):
        pbr=m.get('pbrMetallicRoughness',{})
        mat_tint=tuple(pbr.get('baseColorFactor',[1,1,1,1])[:3])
    # node transforms (assume identity mostly)
    for node in j['nodes']:
        if 'mesh' not in node: continue
        mesh=j['meshes'][node['mesh']]
        for pr in mesh['primitives']:
            pos=accessor(j,binc,pr['attributes']['POSITION'])
            nrm=accessor(j,binc,pr['attributes']['NORMAL']) if 'NORMAL' in pr['attributes'] else None
            uv=accessor(j,binc,pr['attributes']['TEXCOORD_0']) if 'TEXCOORD_0' in pr['attributes'] else None
            idx=accessor(j,binc,pr['indices']).astype(int)
            tris.append((pos,nrm,uv,idx))
    return tris

def rot_mats(ry, rx):
    cy,sy=math.cos(ry),math.sin(ry); cx,sx=math.cos(rx),math.sin(rx)
    Ry=np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])
    Rx=np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
    return Ry@Rx

def render_glb(path, out_size=(520,260), yaw_deg=35, pitch_deg=-8, roll_deg=0, light_dir=(-0.45,0.75,0.5), bg=None, glow=True, palette=None):
    j,binc=load_glb(path)
    try: tex=load_tex(j,binc,path)
    except Exception: tex=Image.new('RGBA',(8,8),(180,190,205,255))
    if palette is not None: tex=palette
    tarr=np.asarray(tex).astype(np.float64)/255.0
    th,tw=tarr.shape[:2]
    prims=compose(j,binc,path,tex)
    # transform
    R=rot_mats(math.radians(yaw_deg), math.radians(pitch_deg))
    if roll_deg:
        cr,sr=math.cos(math.radians(roll_deg)),math.sin(math.radians(roll_deg))
        R=R@np.array([[cr,-sr,0],[sr,cr,0],[0,0,1]])
    allv=[]
    mesh=[]
    for pos,nrm,uv,idx in prims:
        P=pos@R.T
        N=(nrm@R.T) if nrm is not None else None
        mesh.append((P,N,uv,idx))
        allv.append(P)
    allv=np.vstack(allv)
    mn=allv.min(0); mx=allv.max(0); ctr=(mn+mx)/2; ext=(mx-mn)
    # project: x right, y up, z toward viewer
    W,H=out_size
    scale=min((W*0.86)/ext[0], (H*0.80)/ext[1])
    # y flip for image
    def proj(p):
        x=(p[0]-ctr[0])*scale + W/2
        y=-(p[1]-ctr[1])*scale + H/2
        return x,y
    L=np.array(light_dir); L=L/np.linalg.norm(L)
    L2=np.array([0.7,0.35,0.3]); L2/=np.linalg.norm(L2)   # rim orange
    L3=np.array([-0.2,-0.6,0.5]); L3/=np.linalg.norm(L3)  # fill
    faces=[]
    for P,N,uv,idx in mesh:
        for t in range(0,len(idx),3):
            a,b,c=idx[t],idx[t+1],idx[t+2]
            p0,p1,p2=P[a],P[b],P[c]
            n=np.cross(p1-p0,p2-p0)
            ln=np.linalg.norm(n)
            if ln<1e-12: continue
            n/=ln
            view=np.array([0,0,1.0])
            if np.dot(n,view)<-0.02:   # backface (model front faces towards +z mostly)
                n=-n
                facing=False
            else:
                facing=True
            # texture color at centroid
            if uv is not None:
                cu=(uv[a][0]+uv[b][0]+uv[c][0])/3.0; cv=(uv[a][1]+uv[b][1]+uv[c][1])/3.0
                px=int((cu%1.0)*(tw-1)); py=int((cv%1.0)*(th-1))
                col=tarr[py,px,:3]
            else: col=np.array([0.6,0.65,0.75])
            # shading
            diff=max(0.0,np.dot(n,L))
            diff2=max(0.0,np.dot(n,L2))
            fill=max(0.0,np.dot(n,L3))
            h=(L+view); h/=np.linalg.norm(h)
            spec=max(0.0,np.dot(n,h))**24
            # env-ish fresnel rim
            rim=max(0.0,1.0-abs(n[2]))**1.5
            lit = col*(0.30 + 0.85*diff + 0.16*fill) + col*np.array([0.9,0.75,0.55])*(diff2*0.55) + np.array([0.75,0.92,1.0])*spec*0.9 + np.array([0.22,0.55,0.9])*rim*0.35
            if not facing: lit*=0.55
            lit=np.clip(lit,0,1)
            depth=((p0[2]+p1[2]+p2[2])/3.0)
            x0,y0=proj(p0); x1,y1=proj(p1); x2,y2=proj(p2)
            faces.append((depth,[(x0,y0),(x1,y1),(x2,y2)],tuple(int(v*255) for v in lit)))
    faces.sort(key=lambda f:f[0])
    S=3  # supersample
    img=Image.new('RGBA',(W*S,H*S),(0,0,0,0) if bg is None else bg+(255,))
    d=ImageDraw.Draw(img)
    for depth,poly,col in faces:
        d.polygon([(x*S,y*S) for x,y in poly], fill=col+(255,))
    img=img.resize((W,H), Image.LANCZOS)
    if glow:
        # soft glow underlay
        gl=img.filter(ImageFilter.GaussianBlur(14))
        a=np.asarray(gl).astype(np.float64); a[...,3]*=0.35
        gl=Image.fromarray(a.astype(np.uint8))
        base=Image.new('RGBA',(W,H),(0,0,0,0))
        base.alpha_composite(gl); base.alpha_composite(img)
        img=base
    return img
