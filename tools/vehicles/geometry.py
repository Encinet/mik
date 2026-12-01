"""Bake collision geometry from the matching vanilla client jar. Requires Pillow."""
import argparse
from functools import cache
from hashlib import sha256
from io import BytesIO
import gzip
import json
from math import cos, radians, sin
from pathlib import Path
from zipfile import ZipFile

from PIL import Image


def rotate(point, axis, angle):
    i, j = (axis + 1) % 3, (axis + 2) % 3
    c, s = cos(radians(angle)), sin(radians(angle))
    result = list(point)
    result[i], result[j] = point[i] * c - point[j] * s, point[i] * s + point[j] * c
    return result


def box(low, high, transform):
    center = [(a + b) / 2 for a, b in zip(low, high)]
    origin = transform(center)
    edges = []
    for axis in range(3):
        end = center.copy()
        end[axis] = high[axis]
        edge = [b - a for a, b in zip(origin, transform(end))]
        # Edge order and sign describe the same solid. Canonicalize rotated cube variants.
        if edge[max(range(3), key=lambda i: abs(edge[i]))] < 0:
            edge = [-x for x in edge]
        edges.append(tuple(round(x / 16, 7) for x in edge))
    return tuple(round(x / 16, 7) for x in origin) + sum(sorted(edges), ())


def element_box(element, state):
    rotation = element.get('rotation', {})

    def transform(point):
        if rotation:
            origin = rotation['origin']
            point = [a - b for a, b in zip(point, origin)]
            if 'axis' in rotation:
                axis = 'xyz'.index(rotation['axis'])
                angle = rotation['angle']
                point = rotate(point, axis, angle)
                if rotation.get('rescale'):
                    point = [p if i == axis else p / cos(radians(angle)) for i, p in enumerate(point)]
            else:
                for axis in (2, 1, 0):
                    point = rotate(point, axis, rotation.get('xyz'[axis], 0))
            point = [a + b for a, b in zip(point, origin)]
        point = [p - 8 for p in point]
        for axis in (0, 1):
            if angle := state.get('xy'[axis]):
                point = rotate(point, axis, -angle)
        return [p + 8 for p in point]

    return box(element['from'], element['to'], transform)


def sprite_boxes(pixels):
    # Merge equal runs on consecutive rows. Transparent pixels stay outside the solid.
    rectangles = []
    active = {}
    width, height = pixels.size
    for row in range(height + 1):
        runs = set()
        column = 0
        while row < height and column < width:
            if not pixels.getpixel((column, row)):
                column += 1
                continue
            start = column
            while column < width and pixels.getpixel((column, row)):
                column += 1
            runs.add((start, column))
        for run in active.keys() - runs:
            top = active.pop(run)
            rectangles.append(box([16 * run[0] / width, 16 - 16 * row / height, 7.5],
                                  [16 * run[1] / width, 16 - 16 * top / height, 8.5], lambda p: p))
        for run in runs:
            active.setdefault(run, row)
    return tuple(rectangles)


def bake(client):
    shape_ids = {}
    poses = []
    blocks, items = {}, {}
    base = 'assets/minecraft/'
    names = set(client.namelist())

    def shape_id(shape):
        geometry = tuple(sorted(set(shape)))
        return shape_ids.setdefault(geometry, len(shape_ids))

    @cache
    def model(key):
        path = base + 'models/' + key.removeprefix('minecraft:') + '.json'
        if path not in names:
            return {'parent': key}
        own = json.loads(client.read(path))
        resolved = model(own['parent']).copy() if 'parent' in own else {}
        for name in ('display', 'textures'):
            resolved[name] = {**resolved.get(name, {}), **own.get(name, {})}
        if 'elements' in own:
            resolved['elements'] = own['elements']
        return resolved

    def geometry(choice):
        model_data = model(choice['model'])
        elements = model_data.get('elements')
        if not elements or any(any(a >= b for a, b in zip(e['from'], e['to'])) for e in elements):
            return None
        return shape_id(element_box(e, choice) for e in elements if e.get('faces'))

    def alternatives(choice):
        variants = choice if isinstance(choice, list) else [choice]
        values = {geometry(v) for v in variants}
        return values.pop() if len(values) == 1 else None

    for path in sorted(p for p in names if p.startswith(base + 'blockstates/') and p.endswith('.json')):
        state = json.loads(client.read(path))
        rules = []
        for condition, choice in state.get('variants', {}).items():
            properties = dict(token.split('=') for token in condition.split(',') if token)
            rules.append([properties, alternatives(choice)])
        for part in state.get('multipart', []):
            rules.append([part.get('when', {}), alternatives(part['apply'])])
        if any(shape is not None for _, shape in rules):
            blocks[Path(path).stem] = rules

    @cache
    def sprites(layers):
        mask = None
        for texture in layers:
            path = base + 'textures/' + texture.removeprefix('minecraft:') + '.png'
            if path not in names:
                return None
            with Image.open(BytesIO(client.read(path))) as image:
                alpha = image.convert('RGBA').getchannel('A')
            if alpha.width != alpha.height:
                return None  # Animated frame geometry may vary.
            if mask is None:
                mask = alpha
            elif alpha.size == mask.size:
                from PIL import ImageChops
                mask = ImageChops.lighter(mask, alpha)
            else:
                return None
        return shape_id(sprite_boxes(mask)) if mask is not None else None

    for path in sorted(p for p in names if p.startswith(base + 'items/') and p.endswith('.json')):
        item = json.loads(client.read(path))['model']
        if item['type'] != 'minecraft:model':
            continue
        definition = model(item['model'])
        shape = geometry(item)
        if shape is None and definition.get('parent', '').endswith('builtin/generated'):
            layers = tuple(v for k, v in sorted(definition['textures'].items()) if k.startswith('layer'))
            shape = sprites(layers)
        if shape is None:
            continue
        transforms = definition.get('display', {})
        if transforms not in poses:
            poses.append(transforms)
        items[Path(path).stem] = [shape, poses.index(transforms)]

    return {'version': json.loads(client.read('version.json'))['id'],
            'shapes': list(shape_ids), 'blocks': blocks, 'items': items, 'poses': poses}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('client', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    with ZipFile(args.client) as archive:
        data = bake(archive)
    payload = json.dumps(data, separators=(',', ':')).encode()
    args.output.write_bytes(gzip.compress(payload, mtime=0))
    print(f"{data['version']}: {len(data['blocks'])} blocks, {len(data['items'])} items, {len(data['shapes'])} shapes; {sha256(payload).hexdigest()}")
