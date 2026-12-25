import bpy,math,sys
from mathutils import Vector,Matrix
kind,out,res,smp=sys.argv[1],sys.argv[2],int(sys.argv[3]),int(sys.argv[4])
bpy.ops.wm.read_factory_settings(use_empty=True)
sc=bpy.context.scene; sc.render.engine='CYCLES'; sc.render.threads_mode='FIXED'; sc.render.threads=2; sc.cycles.samples=smp; sc.cycles.use_denoising=True
sc.render.resolution_x=sc.render.resolution_y=res; sc.view_settings.view_transform='Standard'; sc.render.film_transparent=kind!='glass'
sc.render.image_settings.color_mode='RGBA'
def lin(h): return tuple(((int(h[i:i+2],16)/255)/12.92 if int(h[i:i+2],16)<11 else ((int(h[i:i+2],16)/255+.055)/1.055)**2.4) for i in (1,3,5))+(1,)
def mat(c,rough=.35,sss=0,coat=0,trans=0,emit=0,c2=None,zr=(-1.3,1.3)):
    m=bpy.data.materials.new('m'); m.use_nodes=True; b=m.node_tree.nodes['Principled BSDF']; b.inputs['Base Color'].default_value=lin(c); b.inputs['Roughness'].default_value=rough
    b.inputs['Subsurface Weight'].default_value=sss; b.inputs['Subsurface Radius'].default_value=(.5,.25,.1); b.inputs['Coat Weight'].default_value=coat; b.inputs['Coat Roughness'].default_value=.12; b.inputs['Transmission Weight'].default_value=trans; b.inputs['IOR'].default_value=1.32 if trans else 1.5
    if c2:
        n=m.node_tree.nodes; l=m.node_tree.links; g=n.new('ShaderNodeNewGeometry'); s=n.new('ShaderNodeSeparateXYZ'); r=n.new('ShaderNodeMapRange'); r.inputs[1].default_value,r.inputs[2].default_value=zr; k=n.new('ShaderNodeValToRGB'); k.color_ramp.elements[0].color=lin(c2); k.color_ramp.elements[1].color=lin(c)
        l.new(g.outputs['Position'],s.inputs[0]); l.new(s.outputs[2],r.inputs[0]); l.new(r.outputs[0],k.inputs[0]); l.new(k.outputs[0],b.inputs['Base Color'])
    if emit: b.inputs['Emission Color'].default_value=lin(c); b.inputs['Emission Strength'].default_value=emit
    return m
def add(me,m,sub=2):
    o=bpy.data.objects.new('o',me); sc.collection.objects.link(o); me.materials.append(m)
    for p in me.polygons: p.use_smooth=True
    if sub: s=o.modifiers.new('s','SUBSURF'); s.levels=s.render_levels=sub
    return o
RX,RZ=(1.0,1.18)
def pillow(size,depth,m,pos,nrm,tip=0):
    v=[];f=[];n=6
    for i in range(n+1):
        for j in range(n+1):
            x,y=2*i/n-1,2*j/n-1
            u=max(0,(1-abs(x)**3.2)*(1-abs(y)**3.2))**.5
            k=1-.10*(x*x*y*y)
            v.append((x*size*k,y*size*k,depth*u))
    for i in range(n):
        for j in range(n): a=i*(n+1)+j; f.append((a,a+n+1,a+n+2,a+1))
    me=bpy.data.meshes.new('p'); me.from_pydata(v,[],f); o=add(me,m,2)
    z=nrm.normalized(); x=Vector((0,0,1)).cross(z).normalized(); y=z.cross(x)
    d=Matrix((( (x+y)/2**.5),((y-x)/2**.5),z)).transposed().to_4x4(); o.matrix_world=Matrix.Translation(pos)@d
def leaf(ang,lean,L,W,T,m,curl=.5,base=.12,z0=1.0):
    n=14;c=12;v=[];f=[]; x=z=0; th=lean*.25
    for i in range(n+1):
        t=i/n; w=W*(math.sin(math.pi*min(1,(t*.80+.20)))**.75)*(1-t**6)+.004
        for j in range(c):
            a=2*math.pi*j/c; px,py=math.cos(a)*w,math.sin(a)*w*T
            # px is sideways, py is thickness along the bend normal
            v.append((x+py*math.cos(th),px,z-py*math.sin(th)))
        x+=math.sin(th)*L/n; z+=math.cos(th)*L/n; th=lean*(.25+.75*t)+curl*t*t
    for i in range(n):
        for j in range(c): a=i*c+j;b=i*c+(j+1)%c; f.append((a,b,b+c,a+c))
    f.append(tuple(range(c-1,-1,-1))); f.append(tuple(range(n*c,n*c+c)))
    me=bpy.data.meshes.new('l'); me.from_pydata(v,[],f); o=add(me,m,2)
    o.matrix_world=Matrix.Translation((math.cos(ang)*base,math.sin(ang)*base,z0))@Matrix.Rotation(ang,4,'Z')
def body(m,scale=1):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=96,ring_count=48); o=bpy.context.object; o.scale=(RX*scale,RX*scale,RZ*scale)
    for p in o.data.polygons:p.use_smooth=True
    o.data.materials.append(m); return o
def scales(m,cols,rows,depth,fillk=.93,phase=0,cut=1.38):
    for r in range(rows):
        la=-math.pi/2+math.pi*(r+.5)/rows*1.0
        if abs(la)>cut: continue
        for c in range(cols):
            lo=2*math.pi*(c+(r%2)*.5)/cols+phase
            p=Vector((RX*math.cos(la)*math.cos(lo),RX*math.cos(la)*math.sin(lo),RZ*math.sin(la))); n=Vector((p.x/RX**2,p.y/RX**2,p.z/RZ**2))
            w=2*math.pi*RX*math.cos(la)/cols
            pillow(min(w,2*math.pi*RX/cols)/2**.5/2*2**.5*.72*fillk*1.0+.02,depth,m,p*.985,n)
def light(kind,e,loc,size,col=(1,1,1)):
    d=bpy.data.lights.new('a','AREA'); d.energy=e; d.size=size; d.color=col; o=bpy.data.objects.new('a',d); sc.collection.objects.link(o); o.location=loc; o.rotation_euler=(Vector((0,0,.4))-Vector(loc)).to_track_quat('-Z','Y').to_euler()
w=bpy.data.worlds.new('w'); sc.world=w; w.use_nodes=True; w.node_tree.nodes['Background'].inputs[0].default_value=(1,.96,.9,1); w.node_tree.nodes['Background'].inputs[1].default_value=.55
ph=-math.pi/2
if kind=='clay':   # many soft scales, full crown
    body(mat('#E2790C',.6)); scales(mat('#FFD23A',.32,.12,.35,c2='#FF8A1F'),11,10,.15,phase=ph)
    g=[mat('#0F8A5F',.4,.1,.3),mat('#1FB277',.4,.1,.3),mat('#5BD99A',.4,.1,.3)]
    for k,(n,le,L,W,o) in enumerate(((7,1.05,1.0,.23,.4),(6,.62,1.25,.24,.1),(4,.2,1.4,.22,.7))):
        for i in range(n): leaf(ph+2*math.pi*i/n+o,le,L,W,.32,g[k],.55 if k<2 else .15,.16-.05*k,1.06)
    light('a',420,(-3,-4,5),3); light('a',130,(4,-2,1),3,(1,.75,.55)); light('a',260,(1,4,4),3)
if kind=='bold':   # few big scales, five leaves
    body(mat('#D9640A',.5)); scales(mat('#FFD234',.25,.12,.6,c2='#FF8F1A'),8,8,.2,1.08,phase=ph,cut=1.2)
    g=mat('#0E9A64',.35,.1,.4); g2=mat('#3FD896',.35,.1,.4); g1=mat('#1DBB7C',.35,.1,.4)
    for a in (0,math.pi): leaf(a-.25*(1 if a==0 else -1),1.0,1.1,.33,.42,g,.5,.14,.95)
    for a in (.0,math.pi): leaf(a-.6*(1 if a==0 else -1),.52,1.3,.32,.42,g1,.15,.12,1.0)
    leaf(ph,.02,1.42,.34,.42,g2,-.05,.05,1.0); leaf(-ph,.3,1.1,.33,.42,g,.3,.1,1.0)
    light('a',400,(-3,-4,5),3); light('a',170,(4,-2,1),3,(1,.8,.6)); light('a',320,(1,4,4),3)
if kind=='glass':
    bpy.ops.mesh.primitive_plane_add(size=30,location=(0,3.2,0),rotation=(math.pi/2,0,0)); q=bpy.context.object
    m=bpy.data.materials.new('bg'); m.use_nodes=True; n=m.node_tree.nodes; l=m.node_tree.links; n.clear(); o=n.new('ShaderNodeOutputMaterial'); e=n.new('ShaderNodeEmission'); g=n.new('ShaderNodeNewGeometry'); s=n.new('ShaderNodeSeparateXYZ'); a=n.new('ShaderNodeMath'); a.operation='ADD'; r=n.new('ShaderNodeMapRange'); r.inputs[1].default_value=-5.5; r.inputs[2].default_value=6.5; k=n.new('ShaderNodeValToRGB')
    k.color_ramp.elements[0].color=lin('#1B1464'); k.color_ramp.elements[1].color=lin('#FF7AA2'); x=k.color_ramp.elements.new(.5); x.color=lin('#7B3FE4')
    l.new(g.outputs['Position'],s.inputs[0]); l.new(s.outputs[0],a.inputs[0]); l.new(s.outputs[2],a.inputs[1]); l.new(a.outputs[0],r.inputs[0]); l.new(r.outputs[0],k.inputs[0]); l.new(k.outputs[0],e.inputs[0]); l.new(e.outputs[0],o.inputs[0]); q.data.materials.append(m)
    gm=mat('#FFFFFF',.04,trans=1); body(mat('#FFC53D',.22,trans=.55,emit=.12)); scales(mat('#FFE9A8',.08,trans=.8,coat=1),8,8,.17,.98,phase=ph,cut=1.2)
    lm=mat('#8CFFD0',.1,trans=.6,coat=1,emit=.08)
    for a in (0,math.pi): leaf(a,.95,1.15,.34,.4,lm,.45,.14,1.0)
    leaf(-math.pi/2,.02,1.35,.36,.4,lm,-.05,.05,1.05); leaf(math.pi/2,.3,1.1,.34,.4,lm,.3,.1,1.05)
    light('a',700,(-3,-4,5),2); light('a',350,(4,-3,1),2); light('a',500,(0,2,5),3)
cd=bpy.data.cameras.new('c'); cam=bpy.data.objects.new('c',cd); sc.collection.objects.link(cam); sc.camera=cam; cd.lens=85
cam.location=(0,-14,1.5); cam.rotation_euler=(Vector((0,0,.52))-cam.location).to_track_quat('-Z','Y').to_euler(); cd.type='ORTHO'; cd.ortho_scale={'clay':4.15,'bold':4.25,'glass':4.25}[kind]
e=bpy.data.objects.new('e',None); sc.collection.objects.link(e)
for o in list(bpy.data.objects):
    if o.type=='MESH': m=o.matrix_world.copy(); o.parent=e; o.matrix_world=m
sc.render.use_persistent_data=True
for f in range(int(sys.argv[5]),90,int(sys.argv[6])):
    if __import__('os').path.exists(f'{out}/{f:02d}.png'): continue
    e.rotation_euler=(0,0,f/90*2*math.pi); sc.render.filepath=f'{out}/{f:02d}.png'; bpy.ops.render.render(write_still=True)
