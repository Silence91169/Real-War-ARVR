# UI-3D asset pipeline (reproducible)

Everything the 3D weapon stages / thumbnails need is generated from open assets by these scripts.
Working inputs are not checked in (zip ~1.7 MB); re-download them into a scratch dir:

```sh
# 1. Kenney Blaster Kit (CC0): https://kenney.nl/assets/blaster-kit  -> unzip into ./kenney_blaster
# 2. Procedural studio HDRI (our own asset) -> studio.hdr
python3 env/make_hdr.py studio.hdr
# 3. Pre-filter it with Filament's cmgen (from filament-v1.71.5-mac.tgz, GitHub releases):
cmgen --deploy=env_out --format=ktx --size=256 --ibl-samples=512 studio.hdr
#    -> env_out/out_ibl.ktx  => copy to app/src/main/assets/env/studio_ibl.ktx
# 4. Recolour + embed textures/emissive mask into the three weapon GLBs:
python3 process_glb.py        # needs ./kenney_blaster and ./processed/ output folder
#    -> processed/{mk17_pulse,raptor50,hornet9}.glb => app/src/main/assets/models3d/
# 5. Software-render PNG thumbnails for cards / ranking rows / fallbacks:
python3 make_thumbs.py .       # -> out_art/thumb_*.png, out_art/art_target.png => res/drawable-nodpi/
```

Tunables:
- `process_glb.py build_palette(...)`: accent hue/sat/value per weapon, gunmetal range, emissive strength, metallic/roughness.
- `make_hdr.py`: softbox positions/colours/intensity — regenerate + re-run cmgen after edits.
- `app/src/main/java/com/realwar/app/ui/gl/Stage3D.kt`: `setupLights()` intensities, `StageCore.ensure` IBL intensity, camera framing in `applyCamera()` (turntable + viewmodel), `configure()` initial yaw/pitch/zoom.
