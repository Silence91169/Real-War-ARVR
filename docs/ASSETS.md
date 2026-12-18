# Real War — 3D Asset Inventory (weapons & AR drone)

Last updated: 2026-12-19 (ARVR/asset-forge pass: procedural PBR weapon + drone upgrade).

## 1. Summary

- **2026-12-19 realistic-finish pass:** `build_models.py` now exports the three weapons with
  `materials_realistic()` (black anodised aluminium, matte polymer, parkerised/worn steel, FDE
  cerakote accents, no glowing strips). Geometry is unchanged; the drone keeps the stylised set.
  Set `RW_GUN_STYLE=stylised` to rebuild the old look. Preview renderer lights are neutral now.

- **All four GLBs are original procedural works** built for Real War (Kotlin + Jetpack Compose + Google Filament 1.71.5
  `gltfio`). **No third-party assets were downloaded in this pass**; no Unity/Unreal/FBX/prefab assets are used, and the
  temp `asset_sources/` folder is not needed.
- Earlier revisions of the three weapons (2026-12-18) were recoloured **Kenney "Blaster Kit" (CC0 1.0)** meshes. They were
  fully replaced by original geometry that keeps the weapon identities, palette and file names. Kenney is still credited
  in `app/src/main/assets/models3d/CREDITS.txt`; no Kenney mesh/UV/texture data remains in the shipped files.
- Every GLB: valid binary glTF 2.0, `pbrMetallicRoughness` materials, embedded PNG textures (no external URIs), float32
  `POSITION`/`NORMAL` + `TEXCOORD_0`, uint16/uint32 indices, outward CCW winding, node names preserved for `Stage3D.kt`
  (`magazine` on all three weapons, `scope` on RAPTOR-50, `rotor_1..4` on the drone).
- Only extension used: `KHR_materials_emissive_strength` (already used by the previous GLBs in this app). **No Draco,
  KTX2/BasisU, meshopt, KHR_texture_transform or other extensions.** No `extensionsRequired`.

## 2. Inventory

| File | What it is | Origin / license | Dimensions W×H×L (m) / half-extent | Size | SHA-256 |
|---|---|---|---|---|---|
| `app/src/main/assets/models3d/mk17_pulse.glb` | MK-17 PULSE — balanced pulse carbine | Original procedural (Real War) | 0.077 × 0.281 × 0.888 / `[0.039, 0.140, 0.444]` | 661,660 B (646 KB) | `b081d6a2390dc4000b56e654dc99bed9ff8edc1cfe1b1fd41936bdada421057e` |
| `app/src/main/assets/models3d/raptor50.glb` | RAPTOR-50 — long precision rail rifle with scope | Original procedural (Real War) | 0.126 × 0.325 × 1.341 / `[0.063, 0.162, 0.670]` | 861,292 B (841 KB) | `235b44e30e3f811a8973d469717eb2d7be5132ed191ad49a90d78ee704182ee4` |
| `app/src/main/assets/models3d/hornet9.glb` | HORNET-9 — compact autocarbine | Original procedural (Real War) | 0.077 × 0.274 × 0.611 / `[0.039, 0.137, 0.306]` | 609,204 B (595 KB) | `b564495603b5265c8280d7af12e1c99d075b8daae670b7ff33f634d3ad20bece` |
| `app/src/main/assets/models3d/drone_quad.glb` | AR Solo quadcopter drone (optional, not wired yet) | Original procedural (Real War) | 0.446 × 0.154 × 0.296 / `[0.223, 0.077, 0.148]` | 515,628 B (504 KB) | `9574f50df3d598eb74147874aa8062b4424fbbe6221f6896536eff03cbcca7d3` |
| `app/src/main/assets/models3d/CREDITS.txt` | Credits / lineage + procedural texture notes | — | — | 1,810 B | — |
| `app/src/main/res/drawable-nodpi/thumb_mk17.png` | MK-17 card thumbnail, RGBA transparent + soft ember glow, 620×295 | Original render | — | 153,315 B | `a29a7a28d160ff87f748b019565e666055ebeee942a3def9bdf01200bb4a722f` |
| `app/src/main/res/drawable-nodpi/thumb_raptor.png` | RAPTOR-50 card thumbnail, RGBA 680×262 | Original render | — | 155,025 B | `f8a9e0a67d08e57652fe78d36386c3a6ed1af307b7b28cd0c1d0f82575baf011` |
| `app/src/main/res/drawable-nodpi/thumb_hornet.png` | HORNET-9 card thumbnail, RGBA 620×365 | Original render | — | 181,483 B | `70f4531335edcaa599ad538b405487145a2053f44e15c8227ca7626bb4bc0f1c` |
| `app/src/main/assets/env/studio_ibl.ktx` | Procedural studio IBL (unchanged) | Original procedural (`tools/ui3d/make_hdr.py` + cmgen) | — | 2,095,448 B | unchanged |

Previous (Kenney-derived) weapon GLBs for reference: `mk17_pulse.glb` 61,763 B, `raptor50.glb` 80,999 B, `hornet9.glb`
85,879 B (all replaced). Total shipped `models3d/` now ≈ 2.65 MB.

### Geometry / node summary

| GLB | Verts | Tris | Materials | Root node → children | Notes |
|---|---|---|---|---|---|
| `mk17_pulse.glb` | 16,486 | 11,248 | 9 | `mk17_pulse` → `magazine` @ `[0,-0.046,0.082]` | Root mesh 15,797 v / 10,840 t; magazine 689 v / 408 t (separate primitive + node) |
| `raptor50.glb` | 20,828 | 17,196 | 12 | `raptor50` → `scope` @ `[0,0.112,0.03]`, `magazine` @ `[0,-0.04,0.052]` | Root 13,804 v / 10,696 t; scope 6,322 v / 6,116 t; magazine 702 v / 384 t |
| `hornet9.glb` | 14,764 | 11,690 | 9 | `hornet9` → `magazine` @ `[0,-0.04,0.044]` | Root 14,192 v / 11,346 t; magazine 572 v / 344 t |
| `drone_quad.glb` | 11,249 | 10,478 | 10 | `drone_quad` → `rotor_1` … `rotor_4` @ `(±0.125, 0.032, ±0.125)` | Each rotor node (762 v / 856 t) = motor bell + ember ring + hub + 2 carbon blades; spin about local Y |

Coordinates: +Y up, +Z toward muzzle / drone nose, metres. Mesh primitives are split by material (1 primitive per
material per node). Node-local mesh coordinates with node `translation` pivots (magazine pivot at the magwell so
`magDrop` can translate the node down; `scope` pivot at optical axis centre; rotor pivots on the motor axis).

### Visual design notes (what changed)

- **MK-17 PULSE (balanced carbine):** machined upper/lower receiver with layered anodized side plates, gasket seam,
  ejection port with serrated steel bolt + brass deflector, ambidextrous charging handle (ember tips), selector/bolt
  catch/mag release (ember), flared magwell with ember lip, full-length Picatinny comb rail (single extruded profile),
  **vented rib-cage handguard** (5 chamfered ribs over dark inner sleeve + exposed barrel, glowing ember charge strips
  on both spine sides, ember slashes on ribs), short bottom accessory rail, raked ribbed foregrip, gas block, exposed
  barrel with ember collar ring, 3-baffle muzzle brake, **skeleton stock** (cheek beam, diagonal strut, butt column,
  tube sleeve + lever, castle nut, buffer tube, ember-striped cheek riser, rubber ribbed butt pad, sling ring),
  raked pistol grip with rubber backstrap + ember cap, trigger guard + curved steel trigger, **compact reflex optic**
  (slim hood, ember-trimmed, coated lens pane, glowing ember reticle dot + tick), folded rear sight with aperture ring,
  hooded front post with ember dot, 30-rd curved magazine (graphite body, anodized ribs, ember baseplate + glowing
  witness strips).
- **RAPTOR-50 (long precision rail rifle):** carbon-fibre **forend** with 5 M-LOK-style slot insets, steel tongues,
  bone accent plate + bolts, ember stripe; long continuous full-length rail; dark anodized receiver with layered side
  plates, visible bolt raceway + serrated steel bolt body, steel bolt handle with **ember knob**, bolt-release ring,
  ember indicators; **large precision scope** (node `scope`): lathed 38 mm objective bell with ember ring + recessed
  convex coated lens, tapered tube, turret saddle, knurled elevation / windage / parallax turrets (ember rings on
  elevation & windage, steel caps), knurled diopter ring, recessed dark ocular lens, two scope rings with clamp ears,
  cross bolts and rail mounts; nitrided heavy barrel with 3 anodized bands + ember band, 3-baffle brake with ember
  collar; **folded bipod** under forend; **skeleton precision stock** (spine beam, cheek beam, butt column, diagonal
  strut + truss post, **bone cheek riser** with bolts + ember inlay, ember butt spacer, ribbed rubber butt pad, QD
  cup); matching grip/trigger group; angled box magazine (larger, ember baseplate + glow strip).
- **HORNET-9 (compact autocarbine):** stubby receiver with **twin ember anodized side panels** split by graphite bars,
  glow dashes, ejection port + bolt, side charging handle (ember knob), pins/controls; short rail + spine; **round
  vented shroud**: 4 hollow graphite ribs with real gaps showing the barrel and 3 glowing ember "energy coil" rings,
  twin steel tie rods, lower spine + short rail, muzzle cap + ember collar, 3-baffle brake; angled rubber-ribbed
  foregrip; **PDW skeleton stock** (hinge block with ember pins, top strut, diagonal lower strut, cheek pad, ember
  spacer, rubber butt pad with ribs, sling loop); matching grip/trigger; **long stick magazine** (graphite body,
  anodized front/rear spines, ember baseplate + glow strips); compact reflex optic (ember reticle), folded rear sight,
  front ring sight with ember dot.
- **DRONE QUAD:** extruded wedge fuselage (graphite) with anodized shoulder plates + ember stripes, raised canopy with
  ember dorsal spine and vent block, rear battery pack with **ember status bar** + steel latch, ventral heat-sink
  plate with fins, **front sensor eye** (anodized bezel, ember ring, glowing coated lens, 2 secondary sensors),
  whip antenna with ember tip, 4 tapered arms with root fairings + ember ticks (front arms), 4 motor pods (anodized
  housing, steel collar, anodized-dark bell, **ember ring**, graphite hub + ember cap, 2-blade carbon prop with
  CW/CCW twist), twin rubber landing skids. `rotor_1` (front-right), `rotor_2` (front-left), `rotor_3` (rear-left),
  `rotor_4` (rear-right).

### Materials (linear `baseColorFactor` in GLB; textures multiply)

| Material | Base colour (sRGB source) | Metallic | Roughness | Textures | Emissive |
|---|---|---|---|---|---|
| `graphite` | `#404955` | 0.22 | 0.54 | detail_base, detail_mr | — |
| `carbon` | `#ffffff` × carbon weave | 0.20 | 0.42 | carbon_base, detail_mr | — |
| `anodized` | `#4d5766` | 0.85 | 0.35 | detail_base, detail_mr | — |
| `anodized_dark` | `#313742` | 0.80 | 0.36 | detail_base, detail_mr | — |
| `steel` | `#cfc9ba` | 1.00 | 0.26 | detail_base, detail_mr | — |
| `steel_dark` | `#6a727e` | 1.00 | 0.30 | detail_base, detail_mr | — |
| `rubber` | `#1b1d21` | 0.00 | 0.86 | detail_base, detail_mr | — |
| `bone` | `#d6d0c2` | 0.16 | 0.46 | detail_base, detail_mr | — |
| `ember_anodized` | `#ff6b19` | 0.42 | 0.38 | detail_base, detail_mr | — |
| `ember_glow` | `#ff7a2c` | 0.00 | 0.45 | — | `[1.0, 0.30, 0.048]` × 2.3 |
| `ember_glow_soft` | `#ff7a2c` | 0.00 | 0.50 | — | `[1.0, 0.30, 0.048]` × 1.1 (defined, unused in final 4) |
| `lens` | `#0c1824` | 0.00 | 0.055 | — | `[0.10, 0.045, 0.018]` × 0.55 |
| `lens_dark` | `#0a1219` | 0.00 | 0.09 | — | — |
| `lens_eye` | `#0a1118` | 0.00 | 0.04 | — | `[1.0, 0.30, 0.055]` × 0.50 |
| `blade` | `#ffffff` × carbon weave | 0.20 | 0.42 | carbon_base, detail_mr | — |

Embedded PNGs (procedural, included only when referenced by that GLB's materials):

| Image | Size | Bytes | Used by |
|---|---|---|---|
| `detail_base.png` | 256×256 RGB | 25,828 | mk17, raptor, hornet, drone (graphite/anodized/steel/rubber/bone/ember_anodized) |
| `detail_mr.png` | 256×256 RGB (G roughness 0.84–1.0, B metallic 0.93–1.0) | 26,812 | same as above + carbon/blade |
| `carbon_base.png` | 128×128 RGB 2×2 twill weave | 17,240 | raptor forend, drone blades |

Samplers: linear/linear-mipmap-linear, REPEAT. Textures add micro-variation only; colour & PBR values come from factors
so the models stay legible under the app's dark ACES tone-mapped studio stage.

## 3. Validation (glTF 2.0 + Filament friendliness)

Tool: `tools/ui3d/validate_glb.py` (offline, numpy + Pillow). Full machine-readable report:
`/private/var/folders/5t/jy_9z11d5zg70m84qr1dk4yw0000gp/T/opencode/assets_preview/validation.json`.

Checks performed on every file: GLB header/version/declared length, 4-byte chunk & bufferView alignment, JSON
structure, accessor component/type validity, accessor & bufferView bounds, declared POSITION min/max vs real data,
finite positions/UVs, unit-length normals (max deviation < 0.02), index ranges & triangle mode, material fields
(`pbrMetallicRoughness`, factor ranges, texture indices), embedded PNG decodability, no external URIs, no disallowed
extensions (Draco / KTX2 / BasisU / meshopt / texture_transform / webp), positive signed volume (outward winding)
per primitive, normal/winding agreement ≥ 0.97, degenerate-triangle count.

| GLB | Result | Errors | Warnings | Signed-volume / winding | Extensions | Images |
|---|---|---|---|---|---|---|
| `mk17_pulse.glb` | PASS | 0 | 0 | all primitives positive, agreement 100 % | `KHR_materials_emissive_strength` | 2 PNG embedded (52.6 KB) |
| `raptor50.glb` | PASS | 0 | 0 | all primitives positive, agreement 100 % | `KHR_materials_emissive_strength` | 3 PNG embedded (69.9 KB) |
| `hornet9.glb` | PASS | 0 | 0 | all primitives positive, agreement 100 % | `KHR_materials_emissive_strength` | 2 PNG embedded (52.6 KB) |
| `drone_quad.glb` | PASS | 0 | 0 | all primitives positive, agreement 100 % | `KHR_materials_emissive_strength` | 3 PNG embedded (69.9 KB) |

Filament notes:
- Only extensions already proven in this app: `KHR_materials_emissive_strength` (was used by the previous GLBs with
  value 0.3; now 2.3 for `ember_glow`, 0.55 / 0.50 for coated lenses — tune in `build_models.py` if bloom is too hot).
- No `KHR_texture_transform`, no tangents / normal maps, no vertex-colour or quantization extensions.
- Node names/translation semantics match what `Stage3D.kt` expects (`magazine` on all weapons, `scope` on RAPTOR-50).
- Not verified on a device/emulator in this pass (subagent instructions forbade adb/phone and Gradle). Preview images
  were produced with the CPU PBR renderer `tools/ui3d/render_pbr.py` (GGX direct lights + analytic studio IBL + ACES +
  bloom approximating the app's Ember Carbon HDRI); on-device Filament brightness should be spot-checked.

## 4. Previews & thumbnails

Preview folder (not shipped): `/private/var/folders/5t/jy_9z11d5zg70m84qr1dk4yw0000gp/T/opencode/assets_preview/`

| File | Content |
|---|---|
| `mk17_pulse_preview.png`, `raptor50_preview.png`, `hornet9_preview.png`, `drone_quad_preview.png` | 1400×720 hero renders on dark studio backdrop |
| `mk17_pulse_sheet.png`, `raptor50_sheet.png`, `hornet9_sheet.png`, `drone_quad_sheet.png` | 1926×1046 2×2 contact sheets (3/4 right, 3/4 left, front-high, close-up) |
| `mk17_closeup_receiver.png`, `mk17_closeup_stock.png`, `raptor_closeup_scope.png`, `raptor_closeup_muzzle.png`, `hornet_closeup_shroud.png`, `hornet_closeup_stock.png`, `drone_closeup_eye.png`, `drone_closeup_rotor.png` | 1200×640 detail renders |
| `thumb_mk17.png`, `thumb_raptor.png`, `thumb_hornet.png`, `thumb_drone.png` | transparent RGBA card renders (same pipeline as shipped thumbs; `thumb_drone.png` not shipped) |
| `thumbs_sheet.png` | all four thumbnails on a dark stage for quick review |
| `validation.json` | full validator output |

Shipped thumbnails (`app/src/main/res/drawable-nodpi/thumb_mk17.png` 620×295, `thumb_raptor.png` 680×262,
`thumb_hornet.png` 620×365) are regenerated from the new GLBs: RGBA, transparent background, soft dark-ember glow
underlay, rendered at 1240 px wide with 2× supersampling then trimmed and downsampled (LANCZOS). Same role and
file names as before (`Armory` cards, Rankings rows, `WeaponThumb` fallback). `art_target.png` was not touched.

## 5. Rebuilding

```sh
# 1) Build the four GLBs into app/src/main/assets/models3d/ (numpy + Pillow only, no Blender/GPU)
python3 tools/ui3d/build_models.py
#    optional: python3 tools/ui3d/build_models.py --out /tmp/out --only raptor

# 2) Validate (glTF 2.0 structure, winding, extensions, embedded images)
python3 tools/ui3d/validate_glb.py app/src/main/assets/models3d/*.glb

# 3) Render previews + sheets + transparent card thumbnails (~2 min, CPU)
python3 tools/ui3d/make_previews.py --preview-dir /path/to/assets_preview \
    --thumbs-dir app/src/main/res/drawable-nodpi
#    optional: --only mk17|raptor|hornet|drone  --no-sheets  --no-thumbs
```

Scripts in `tools/ui3d/`:
- `forge.py` — procedural mesh kernel (chamfer box, chamfered extrusion + ear-clipping triangulation, lathe/revolve,
  rods, spheres, angle-based smooth normals, box-projected UVs, procedural PNG textures, GLB 2.0 writer).
- `build_models.py` — material library, shared gun greebles (comb rail, muzzle brake, rings, bolts, grips, trigger
  groups, reflex optic, front/rear sights, scope ring mounts, blades) and the four asset definitions.
- `render_pbr.py` — CPU z-buffer PBR renderer (loads GLB, perspective fit, Cook-Torrance GGX + analytic softbox IBL,
  SSAO-lite cavity, bloom, ACES, transparent/studio compositing) used for previews & thumbnails; CLI for single views.
- `validate_glb.py` — offline GLB validator (section 3).
- `make_previews.py` — per-asset hero/sheet/close-up/thumbnail render jobs.
- Legacy (earlier Kenney CC0 pipeline, no longer used by the shipped assets): `process_glb.py`, `softrender.py`,
  `make_thumbs.py`, `make_hdr.py` (IBL generator, still current for `studio_ibl.ktx`).

Reference files kept in the temp workdir from the earlier pass (not shipped): Kenney Blaster Kit zip/extracted at
`/private/var/folders/5t/jy_9z11d5zg70m84qr1dk4yw0000gp/T/opencode/ui3d/kenney_blaster*`.

## 6. Licensing

- Shipped assets: original project work (no third-party licence obligations); `CREDITS.txt` in `models3d/` records the
  Kenney CC0 lineage note. No `asset_sources/` downloads were made for this pass.
- Filament (Apache-2.0) and Kenney Blaster Kit (CC0 1.0) are unchanged dependencies/references documented elsewhere.

## 7. Not done / open items

- No on-device or emulator check (per instructions: no adb/phone, no Gradle/Kotlin edits). `Stage3D.kt` needs no
  changes for the three weapons (`weaponModelAsset()` paths unchanged); the new `drone_quad.glb` is not referenced by
  Kotlin yet.
- `magazine` drop / `scope` / `rotor_*` animation hooks are authored (named nodes, pivots) but not wired by this subagent.
- Emissive strengths (2.3 / 0.55 / 0.50) are tuned for the CPU preview; if Filament bloom on device is too strong,
  lower `emissiveStrength` for `ember_glow`/`lens_eye` in `build_models.py` and rebuild.
