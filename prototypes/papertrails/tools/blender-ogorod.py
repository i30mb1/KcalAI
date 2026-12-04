"""Огород в сумерках в Blender Cycles из тех же моделей (art-src/ogorod/3d/*_m.glb) — проверка: даёт ли честный свет
картинку уровня кадра-цели (art-src/ogorod/target/target-3.jpg).

    blender -b -P tools/blender-ogorod.py -- <out.png> [samples] [night|day]
"""
import bpy, sys, math, random
from mathutils import Vector

argv = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
OUT = argv[0] if argv else 'ogorod.png'
SAMPLES = int(argv[1]) if len(argv) > 1 else 96
NIGHT = (argv[2] if len(argv) > 2 else 'night') == 'night'
DIR = __file__.replace('\\', '/').rsplit('/tools/', 1)[0] + '/art-src/ogorod/3d/'
random.seed(4)
R = random.uniform

bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene
sc.render.engine = 'CYCLES'
sc.cycles.device = 'GPU'
prefs = bpy.context.preferences.addons['cycles'].preferences
for t in ('OPTIX', 'CUDA'):
    try:
        prefs.compute_device_type = t; prefs.get_devices()
        for d in prefs.devices: d.use = True
        break
    except Exception: pass
sc.cycles.samples = SAMPLES
sc.cycles.use_denoising = True
sc.render.resolution_x, sc.render.resolution_y = 1376, 768
sc.view_settings.view_transform = 'AgX'
sc.view_settings.look = 'AgX - Punchy' if NIGHT else 'AgX - Base Contrast'

# ---------------------------------------------------------------- модели: шаблон на модель, копии — связанные
H = {'pumpkin_house': 1.35, 'cabbage_house': 1.25, 'onion_house': 1.6, 'leek_house': 1.7, 'lantern': 0.95, 'tree': 2.0,
     'sign': 0.55, 'barrel': 0.38, 'cabbage': 0.32, 'carrot_bed': 0.42, 'beet': 0.45, 'pumpkin': 0.36, 'corn': 1.25, 'fence': 0.34}
GLOW = {'pumpkin_house', 'cabbage_house', 'onion_house', 'leek_house', 'lantern'}
proto = {}
hidden = bpy.data.collections.new('protos'); sc.collection.children.link(hidden)


def felt_material(mat, glow):
    """Войлок: ворс (sheen), шероховатость 1; у домов и фонаря — тёплые яркие пиксели раскраски светятся."""
    nt = mat.node_tree
    bsdf = next(n for n in nt.nodes if n.type == 'BSDF_PRINCIPLED')
    bsdf.inputs['Roughness'].default_value = 1.0
    bsdf.inputs['Metallic'].default_value = 0.0
    if 'Sheen Weight' in bsdf.inputs: bsdf.inputs['Sheen Weight'].default_value = 0.25; bsdf.inputs['Sheen Roughness'].default_value = 0.5
    if 'Specular IOR Level' in bsdf.inputs: bsdf.inputs['Specular IOR Level'].default_value = 0.2
    if not (glow and NIGHT): return
    link = next((l for l in nt.links if l.to_socket == bsdf.inputs['Base Color']), None)
    if not link: return
    col = link.from_socket
    sep = nt.nodes.new('ShaderNodeSeparateColor'); nt.links.new(col, sep.inputs[0])
    # маска окна: r высокий, g средне-высокий, b низкий (линейные значения)
    def ramp(sock, a, b, inv=False):
        m = nt.nodes.new('ShaderNodeMapRange'); nt.links.new(sock, m.inputs[0])
        m.inputs[1].default_value, m.inputs[2].default_value = a, b
        if inv: m.inputs[3].default_value, m.inputs[4].default_value = 1, 0
        return m.outputs[0]
    mul1 = nt.nodes.new('ShaderNodeMath'); mul1.operation = 'MULTIPLY'
    nt.links.new(ramp(sep.outputs[0], 0.7, 0.85), mul1.inputs[0]); nt.links.new(ramp(sep.outputs[1], 0.45, 0.65), mul1.inputs[1])
    mul2 = nt.nodes.new('ShaderNodeMath'); mul2.operation = 'MULTIPLY'
    nt.links.new(mul1.outputs[0], mul2.inputs[0]); nt.links.new(ramp(sep.outputs[2], 0.45, 0.65, True), mul2.inputs[1])
    bsdf.inputs['Emission Color'].default_value = (1.0, 0.62, 0.25, 1)
    nt.links.new(mul2.outputs[0], bsdf.inputs['Emission Strength'])
    sm = nt.nodes.new('ShaderNodeMath'); sm.operation = 'MULTIPLY'; sm.inputs[1].default_value = 14.0
    nt.links.new(mul2.outputs[0], sm.inputs[0]); nt.links.new(sm.outputs[0], bsdf.inputs['Emission Strength'])


for name, h in H.items():
    before = set(bpy.data.objects)
    bpy.ops.import_scene.gltf(filepath=DIR + name + '_m.glb')
    meshes = [o for o in bpy.data.objects if o not in before and o.type == 'MESH']
    bpy.ops.object.select_all(action='DESELECT')
    for o in meshes: o.select_set(True)
    bpy.context.view_layer.objects.active = meshes[0]
    if len(meshes) > 1: bpy.ops.object.join()
    o = bpy.context.view_layer.objects.active
    bpy.ops.object.parent_clear(type='CLEAR_KEEP_TRANSFORM')
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    for x in [x for x in bpy.data.objects if x not in before and x != o]: bpy.data.objects.remove(x)
    bb = [Vector(c) for c in o.bound_box]
    mn = Vector((min(v.x for v in bb), min(v.y for v in bb), min(v.z for v in bb)))
    mx = Vector((max(v.x for v in bb), max(v.y for v in bb), max(v.z for v in bb)))
    k = h / (mx.z - mn.z)
    o.data.transform(__import__('mathutils').Matrix.Translation(Vector((-(mn.x + mx.x) / 2, -(mn.y + mx.y) / 2, -mn.z))))
    o.data.transform(__import__('mathutils').Matrix.Scale(k, 4))
    for m in o.data.materials: felt_material(m, name in GLOW)
    for c in o.users_collection: c.objects.unlink(o)
    hidden.objects.link(o); o.hide_render = True; o.hide_viewport = True
    proto[name] = (o, (mx.x - mn.x) * k)

world_col = bpy.data.collections.new('world'); sc.collection.children.link(world_col)


def put(name, x, y, rz=0.0, s=1.0):
    """В Blender z — вверх; план огорода: x вправо, y вглубь (от камеры)."""
    src = proto[name][0]
    o = bpy.data.objects.new(name, src.data); world_col.objects.link(o)
    o.location = (x, y, 0); o.rotation_euler = (0, 0, rz); o.scale = (s, s, s)
    return o


def felt_mat(name, color, scale=60.0, bump=0.35):
    m = bpy.data.materials.new(name); m.use_nodes = True
    nt = m.node_tree; b = nt.nodes['Principled BSDF']
    b.inputs['Roughness'].default_value = 1.0
    if 'Sheen Weight' in b.inputs: b.inputs['Sheen Weight'].default_value = 0.15
    noise = nt.nodes.new('ShaderNodeTexNoise'); noise.inputs['Scale'].default_value = scale; noise.inputs['Detail'].default_value = 12
    big = nt.nodes.new('ShaderNodeTexNoise'); big.inputs['Scale'].default_value = 0.6
    mix = nt.nodes.new('ShaderNodeMix'); mix.data_type = 'RGBA'; mix.inputs[0].default_value = 0.25
    c = Vector(color)
    nt.links.new(big.outputs['Fac'], mix.inputs[0])
    mix.inputs[6].default_value = (*c * 0.8, 1); mix.inputs[7].default_value = (*(c * 1.15), 1)
    nt.links.new(mix.outputs[2], b.inputs['Base Color'])
    bm = nt.nodes.new('ShaderNodeBump'); bm.inputs['Strength'].default_value = bump
    nt.links.new(noise.outputs['Fac'], bm.inputs['Height']); nt.links.new(bm.outputs['Normal'], b.inputs['Normal'])
    return m


def plane(name, w, d, x, y, z, mat):
    bpy.ops.mesh.primitive_plane_add(size=1, location=(x, y, z)); o = bpy.context.object; o.name = name
    o.scale = (w, d, 1); o.data.materials.append(mat)
    for c in o.users_collection: c.objects.unlink(o)
    world_col.objects.link(o); return o


def box(name, w, d, h, x, y, mat):
    bpy.ops.mesh.primitive_cube_add(size=1, location=(x, y, h / 2)); o = bpy.context.object; o.name = name
    o.scale = (w, d, h); o.data.materials.append(mat)
    bpy.ops.object.modifier_add(type='BEVEL'); o.modifiers[-1].width = 0.03; o.modifiers[-1].segments = 3
    for c in o.users_collection: c.objects.unlink(o)
    world_col.objects.link(o); return o


GRASS = felt_mat('grass', (0.08, 0.22, 0.12) if NIGHT else (0.18, 0.32, 0.10))
SOIL = felt_mat('soil', (0.10, 0.05, 0.025), 80, 0.6)
PATH = felt_mat('path', (0.62, 0.50, 0.33))
plane('ground', 80, 80, 0, 10, 0, GRASS)

# тропа: петляет вглубь; лента из коротких кусков
path_x = lambda y: math.sin(y * 0.22) * 1.2 + math.sin(y * 0.08 + 1) * 0.7
verts, faces = [], []
for i in range(161):
    y = -6 + i * 0.25; x = path_x(y); w = 0.62 * (1 + 0.06 * math.sin(i))
    verts += [(x - w, y, 0.025), (x + w, y, 0.025)]
    if i: a = (i - 1) * 2; faces.append((a, a + 1, a + 3, a + 2))
me = bpy.data.meshes.new('path'); me.from_pydata(verts, [], faces); me.materials.append(PATH)
po = bpy.data.objects.new('path', me); world_col.objects.link(po)


def fence_line(x0, y0, x1, y1):
    L = math.hypot(x1 - x0, y1 - y0); fw = proto['fence'][1] * 0.92; n = max(1, round(L / fw)); rz = math.atan2(y1 - y0, x1 - x0)
    for i in range(n):
        t = (i + 0.5) / n; put('fence', x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, rz, L / n / fw)


def plot(cx, cy, w, d, kind):
    box('soil', w, d, 0.08, cx, cy, SOIL)
    x0, x1, y0, y1 = cx - w / 2, cx + w / 2, cy - d / 2, cy + d / 2
    if kind == 'corn':
        x = x0 + 0.25
        while x < x1:
            y = y0 + 0.25
            while y < y1: put('corn', x + R(-.06, .06), y + R(-.06, .06), R(0, 6), R(.85, 1.15)); y += 0.42
            x += 0.42
    else:
        rows = max(2, round(d / 0.5))
        for r in range(rows):
            y = y0 + (r + 0.5) * d / rows
            k = ('beet' if r % 2 else 'carrot_bed') if kind == 'mix' else kind
            step = {'cabbage': 0.42, 'pumpkin': 0.55}.get(k, 0.34)
            x = x0 + step / 2 + 0.05
            while x < x1 - step / 3:
                put(k, x + R(-.03, .03), y, R(0, 6) if k in ('cabbage', 'pumpkin') else R(-.4, .4), R(.9, 1.1)); x += step
    fence_line(x0, y0 - 0.08, x1, y0 - 0.08); fence_line(x0, y1 + 0.08, x1, y1 + 0.08)
    fence_line(x0 - 0.08, y0, x0 - 0.08, y1); fence_line(x1 + 0.08, y0, x1 + 0.08, y1)


lanterns = []
y = -3.0
kinds = ['carrot_bed', 'cabbage', 'mix', 'pumpkin', 'beet', 'corn']
while y < 26:
    d = R(2.0, 2.6)
    for side in (-1, 1):
        px = path_x(y); w = R(2.6, 3.4); cx = px + side * (1.05 + w / 2 + 0.15)
        plot(cx, y, w, d, random.choice(kinds))
        ox = cx + side * (w / 2 + 1.3)
        r = random.random()
        if r < 0.65:
            put(random.choice(['pumpkin_house', 'cabbage_house', 'onion_house', 'leek_house']), ox, y + R(-.3, .3), -side * R(0.2, 0.5), R(1.2, 1.4))
            if random.random() < 0.6: put('barrel', ox + side * 0.8, y - 0.5, R(0, 6))
            put('pumpkin', ox - side * 0.7, y - 0.8, R(0, 6), 1.2)
        else:
            put('tree', ox + side * R(0, .6), y, R(0, 6), R(1.0, 1.3))
        put('tree', ox + side * R(2.6, 4.2), y + R(-1.2, 1.2), R(0, 6), R(1.0, 1.4))
    ly = y + R(0.9, 1.3); ls = -1 if len(lanterns) % 2 else 1; lx = path_x(ly) + ls * 0.82
    put('lantern', lx, ly, math.pi if ls > 0 else 0); lanterns.append((lx - ls * 0.22, ly))
    y += R(3.0, 3.6)

# ---------------------------------------------------------------- свет
if NIGHT:
    for (x, ly) in lanterns:
        l = bpy.data.lights.new('lamp', 'POINT'); l.energy = 160; l.color = (1.0, 0.55, 0.22); l.shadow_soft_size = 0.08
        o = bpy.data.objects.new('lamp', l); world_col.objects.link(o); o.location = (x, ly, 0.42)
    moon = bpy.data.lights.new('moon', 'SUN'); moon.energy = 0.9; moon.color = (0.55, 0.65, 1.0); moon.angle = 0.05
    mo = bpy.data.objects.new('moon', moon); world_col.objects.link(mo); mo.rotation_euler = (math.radians(50), 0, math.radians(200))
    bg, strength = (0.04, 0.07, 0.2), 1.2
else:
    sun = bpy.data.lights.new('sun', 'SUN'); sun.energy = 3.5; sun.color = (1, 0.85, 0.65); sun.angle = 0.1
    so = bpy.data.objects.new('sun', sun); world_col.objects.link(so); so.rotation_euler = (math.radians(55), 0, math.radians(160))
    bg, strength = (0.9, 0.75, 0.55), 0.7
w = bpy.data.worlds.new('w'); w.use_nodes = True
w.node_tree.nodes['Background'].inputs[0].default_value = (*bg, 1); w.node_tree.nodes['Background'].inputs[1].default_value = strength
sc.world = w
# дымка: лёгкий объёмный туман
vol = bpy.data.materials.new('haze'); vol.use_nodes = True
nt = vol.node_tree; nt.nodes.remove(nt.nodes['Principled BSDF'])
pv = nt.nodes.new('ShaderNodeVolumePrincipled'); pv.inputs['Density'].default_value = 0.012 if NIGHT else 0.008
pv.inputs['Color'].default_value = (0.3, 0.38, 0.7, 1) if NIGHT else (1, 0.85, 0.65, 1)
nt.links.new(pv.outputs[0], nt.nodes['Material Output'].inputs['Volume'])
bpy.ops.mesh.primitive_cube_add(size=1, location=(0, 12, 3)); hz = bpy.context.object; hz.scale = (60, 60, 6); hz.data.materials.append(vol)

# ---------------------------------------------------------------- камера: сверху под углом, длинный объектив, малая глубина резкости
cam = bpy.data.cameras.new('cam'); cam.lens = 38
cam.dof.use_dof = True; cam.dof.aperture_fstop = 0.35
co = bpy.data.objects.new('cam', cam); sc.collection.objects.link(co); sc.camera = co
co.location = (0.6, -11.5, 5.2)
focus = Vector((path_x(3) * 0.8, 3.0, 0.3))
co.rotation_euler = (focus - co.location).to_track_quat('-Z', 'Y').to_euler()
cam.dof.focus_distance = (focus - co.location).length
sc.render.filepath = OUT
bpy.ops.render.render(write_still=True)
