"""Turns the Tamil Nadu border (GeoJSON from `osmium export`) into two shapes.

state.geojson  the state itself: a venue must lie inside it
cut.geojson    the state plus about 5 km, without holes: roads are cut with this one, so that a route
               through Puducherry or just across the border is not broken in two

usage: python area.py border.geojson out_dir
"""
import json
import sys

from shapely.geometry import MultiPolygon, Polygon, mapping, shape
from shapely.ops import unary_union


def polygons(g):
    return list(g.geoms) if isinstance(g, MultiPolygon) else [g]


def main(src, out):
    found = [f for f in json.load(open(src, encoding="utf-8"))["features"]
             if f["geometry"]["type"] in ("Polygon", "MultiPolygon") and f["properties"].get("ISO3166-2") == "IN-TN"]
    if not found:
        sys.exit("The Tamil Nadu border is not in this extract, or it is not closed")
    state = unary_union([shape(f["geometry"]).buffer(0) for f in found])
    # 130,000 km2 is about 10.7 square degrees at this latitude. A broken border would be far off.
    if not 9 < state.area < 14:
        sys.exit(f"The border looks wrong: {state.area:.2f} square degrees")
    wide = unary_union([Polygon(p.exterior) for p in polygons(state.buffer(0.045))]).simplify(0.005)
    for name, g in (("state", state.simplify(0.0002)), ("cut", wide)):
        json.dump({"type": "FeatureCollection", "features": [{"type": "Feature", "properties": {}, "geometry": mapping(g)}]},
                  open(f"{out}/{name}.geojson", "w"))
    print(f"border ok: {state.area:.2f} square degrees, bounds {[round(b, 3) for b in state.bounds]}")


if __name__ == "__main__":
    main(*sys.argv[1:])
