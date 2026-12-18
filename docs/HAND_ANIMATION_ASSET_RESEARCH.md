# Realistic first-person hand + gun animation — asset sourcing & Filament pipeline research

**Date:** 2026-12-19 · **Scope:** research only (no app code, assets, gradle or tests touched).
**Question:** where do realistic, legally reusable rigged first-person arms/gloves + weapons + animations come from,
and how do they get into Real War's Filament 1.71.5 `gltfio` viewmodel?

**How this was researched.** Live HTTP fetches on 2026-12-19: Sketchfab Data API v3 (search + model detail for every
candidate), Fab public search endpoint, GitLab API (Xonotic), jsDelivr / raw file fetches, OpenGameArt, Wikipedia,
download.blender.org, Blender / Filament source at tag `v1.71.5`. Filament Java API names were verified **twice**:
by downloading the exact Maven Central AARs (`gltfio-android-1.71.5.aar`, `filament-android-1.71.5.aar`) and running
`javap -public` on `classes.jar`, and from the `v1.71.5` Java sources on GitHub. The web-search tool was unavailable
(HTTP 402), so discovery used the Sketchfab/Fab/GitLab APIs, direct site fetches and Wikipedia; DuckDuckGo/Bing HTML
were partially usable. Anything that could only be seen behind a login (Sketchfab downloads, Mixamo library, Fab
product pages, RPM docs) is marked **login-gated / not verified** — no login was attempted and nothing was downloaded.

---

## 0. Executive verdict

1. **There is no CC0, realistic, finger-rigged, animated first-person arms + gun pack in the open repositories
   checked** (OpenGameArt, Quaternius, Kenney, Xonotic, etc.). CC0 options are low-poly/stylised, rig-only, or 2D sprites.
2. **Free realistic material does exist on Sketchfab under CC-BY 4.0** — one-man studios who rigged commercial-style
   FP arms + weapons in Blender and published full clip sets: **Cransh (`@ccransh`)** with 10+ downloadable packs
   (hands by DJMaesen `@bumstrum`, 5–8 clips each, 9k–46k faces), **BarcodeGames** (M4 pack: Draw/Fire/Reload/
   Reload Empty/Holster; Kriss Vector: Shoot/Reload/Draw/Hide), **Vlasov Daniil (`@dan741vlasov`)**, **DJMaesen**
   (the CC-BY FP arms rig that many Cransh packs build on: 7,028 / 7,240 faces for the rig alone, 21,947 faces with pistol) and **David Fischer**
   (8,152-face FP hands, `.blend` + `.fbx`). All are **CC-BY 4.0** (credit required, commercial use allowed), all
   downloads are **manual, logged-in Sketchfab downloads** (glTF/GLB, original `.blend` when the uploader attached it).
3. **Mixamo is not an FP-arms source.** Adobe's own FAQ (verified) says Mixamo is free with an Adobe ID and royalty-free
   for commercial projects including video games, but the auto-rigger and animation library are **bipedal full-body
   humanoids only** — third-person, not viewmodel hands, not open source, FBX download requires an Adobe login.
4. **Open-source FPS games with first-person hands are all stylised and copyleft.** The best-documented is **Xonotic**
   (GPLv3+; `models/weapons/h_*.iqm` + `.framegroups` with `fire`, `fire2`, `idle`, `reload` — frame-group clips on
   hand+weapon models, 2006-era arena-shooter art). Tremulous (media CC-BY-SA 2.5) and Red Eclipse (content
   CC-BY-SA) are also copyleft; Urban Terror, Smokin' Guns, AssaultCube and Warsow/Warfork have non-free or
   NC/ND media. None gives realistic gloved fingers.
5. **Paid realistic packs on Fab are cheap enough to be a real fallback** (verified starting prices 2026-12-19):
   FPS Arms Rigged $6.99, FPS Arms 01 (Rigged) $13.99, FPS Arms Procedural Animations $16.99, Animated First
   Person Arms Pack $34.99, Tactical FPS Animation Pack – Assault Rifle $59.99 (Personal/Professional tiers).

### Recommended sourcing plan (top 3 paths)

| # | Path | What | Cost | Time to first in-app clip | Legal risk | Verdict |
|---|---|---|---|---|---|---|
| **A** | **Sketchfab CC-BY 4.0 packs → Blender retarget/cleanup → single skinned GLB** | Start with Cransh "Animated FPS hands (rifle animation pack)" (8 clips) + BarcodeGames M4 pack (5 clips) + DJMaesen arms; inspect, pick the cleanest hand rig, re-skin Real War's own MK-17 / RAPTOR-50 / HORNET-9 meshes (or keep a CC-BY weapon for the first spike), export one GLB | $0 | 1–2 days for a spike; 1–2 weeks for production quality | **Low–medium**: CC-BY 4.0 is fine on a public GitHub repo + Play app with a credit screen/CREDITS; risk is uploader-declared upstream provenance and variable quality (Cransh notes "glitchy vertices" / "left arm a bit laggy" on two packs) | **Primary path** |
| **B** | **Custom build on CC-BY / CC0 base hands + Real War's own weapons** | Use DJMaesen FP arms or David Fischer hands or MakeHuman (CC0) forearms → model tactical gloves in Blender → 40–45-bone rig with per-finger FK bones → author original clips (Idle, ADS, Fire, Reload_Tactical, Reload_Empty, Draw) on our three procedural PBR guns | $0 cash, 2–4 weeks of skilled Blender work (or commission) | 1–2 weeks to a rough set; 3–4 weeks polished | **Lowest**: no third-party animation IP; only attribution for the base hands if CC-BY | **Production path / fallback if A fails QA** |
| **C** | **Paid Fab pack** | Animated First Person Arms Pack ($34.99) / Tactical FPS Animation Pack – Assault Rifle ($59.99) / FPS Arms Rigged ($6.99) — FBX, commercial licence tiered Personal/Professional | $7–60 per pack | 1–3 days | **Low** if the Fab licence tier covers the distribution; must read the actual product licence (not fetched) | **Buy if A's quality is not enough and time matters** |

Not recommended as a foundation: Mixamo (third-person, login-gated, not open), Xonotic/Tremulous/Red Eclipse (GPL /
CC-BY-SA copyleft + stylised), Urban Terror / Smokin' Guns / AssaultCube / Warfork (non-free, NC or ND media).

---

## 1. Quality target — what Light Wars actually does (context only, nothing to copy)

From `reverse-engineering/lightwars/motion/analysis/asset_findings.json` and
`docs/LIGHT_WARS_GUN_MOTION_SPEC.md` §11:

| Aspect | Light Wars (from decoded Unity data) |
|---|---|
| Scene rig | `Arms/root/...` with IK hand bones `ik_hand_root`, `ik_hand_gun`, `ik_hand_l|r`, `hand_l/r`, `weapon_r`, `Camera`, `camera_bone` |
| Controllers | `AC_FPS_SciFi`, `AC_Overlay_SciFi_RPG90`, `AC_Magazine`; 223 `AnimationClip`s in the data pack; 23 FP weapon families (AK105, ARX, MX16A4, WK-11, …) |
| WK-11 Viper first-person clips | `Idle_Pose` 0.167 s (rest pose, 523 bindings, 60 Hz), `Quick_Draw` 0.833 s (IK gun target travels 3.93 units, settles ~0.50 s), `Reload_Empty` 4.167 s (198 streamed curves), `Reload_Tactical` 3.467 s (201 curves). Reload starts/ends on `Idle_Pose` |
| Weapon-only clips | `Fire` / `Fire_Empty` 0.667 s (bolt blowback 33→67 ms, back by 133 ms; hammer/trigger ~133 ms; rest is idle tail), `Idle` 0.083 s, `Reload_Tac` 3.467 s, `Reload_Empty` 4.167 s (bolt, charging handle, magazine, cartridge) |
| Reload choreography (empty) | Gun target raises 0.06–0.08 m + pitches up to 94° at 10–20 %; left-hand IK target reaches 0.71 m / 170–177° onto magazine (10–20 %), withdraws by 40 %; second return at 55–65 % for mag insert; 65–80 % small re-tilt / bolt rack; settle by 85–90 %. Right hand IK target never moves |
| Hand fitting data | `PackHandSeats.json` (left reload hand-seat overrides at phases 0.20/0.45/0.70 empty & tactical), `SupportHolds.json` (two-hand support poses, 10 finger quats + 5 tip quats), `TacticalGripFits.json` (5 left / 7 right finger-fit presets) |
| Aiming | No ADS clip for Viper (procedural aim); RPG90 has LowReady↔ADS clips. Playback speed on device ≈ 1.95× for reload |
| Implication | The bar is **per-finger hands that physically leave the gun, grab the magazine, drop/insert it, rack the charging handle, with a tilting weapon** — i.e. a real hand IK/pose system baked to clips, not a whole-gun wiggle. Real War today only moves the whole gun (`Stage3D.kt` viewmodel) and has no hands |

---

## 2. Candidate assets

`faces` = Sketchfab `faceCount` (≈ triangles for triangulated meshes); `verts` = `vertexCount`; `clips` = Sketchfab
`animationCount`; `textures` = `textureCount`. All data from the Sketchfab model-detail API on 2026-12-19; licences are
as declared by the uploader (`license.requirements` quoted from the API). Download = Sketchfab "Download 3D Model"
button requires a logged-in account; the download API returns `401 Authentication credentials were not provided`
without a token (verified).

### 2.1 Sketchfab — free realistic FPS arms / weapon animation packs (CC-BY 4.0 and CC0)

| # | Asset (URL) | Author / uploader | Licence | Format | Style / realism | Faces / verts / clips / textures | Rig & animation content | Conversion effort | Verdict |
|---|---|---|---|---|---|---|---|---|---|
| 1 | **Animated FPS hands (rifle animation pack)** — https://sketchfab.com/3d-models/animated-fps-hands-rifle-animation-pack-5f2d0ed780a94724b36ab505f7564057 | Cransh (@ccransh), pub 2022-07-18 | **CC-BY 4.0** | Sketchfab auto-convert (glTF/GLB); original format not confirmed | Realistic-mid: FP arms (DJMaesen) + Adaptive Combat Rifle (doomsentinel), 2K-style textures, 5 materials | 26,702 / 14,103 / **8** / 23 | Hands + full rifle rigged and animated in Blender (8 clips; names not exposed by API). Description warns "Rifle has some glitchy vertices … in blender it working well" | Low–medium: download glTF/GLB → check vertex artifacts, re-skin to our gun | **Top pick for clip structure** |
| 2 | **FPS AK-74m animations** — https://sketchfab.com/3d-models/fps-ak-74m-animations-94be8385c402474cacd39bc096c6ca14 | Cransh (@ccransh), pub 2022-12-08 | **CC-BY 4.0** | glTF/GLB convert | Realistic-mid FPS viewmodel; AK-74m by creationwasteland + FP-ARMS by DJMaesen | 40,024 / 20,823 / **8** / – | Rifle + arms rig, 8 clips (rifle-appropriate: likely idle/fire/reload/draw variants — verify after download) | Medium: heavier (40k faces); good animation reference | Recommended #2 |
| 3 | **FPS pistol animations** — https://sketchfab.com/3d-models/fps-pistol-animations-0d7a343dcb6f401197a73c91aee93f6d | Cransh (@ccransh), pub 2022-08-23 | **CC-BY 4.0** | glTF/GLB convert | Realistic-mid: DJMaesen FP arms + Springfield XD Mod.2 by raimeiyonke | 32,670 / 16,607 / **5** / 8 | 5 pistol clips (names not exposed by API — inspect after download) | Low–medium | Good pistol reference for HORNET-9 sidearm-style poses |
| 4 | **SMG FPS Animations** — https://sketchfab.com/3d-models/smg-fps-animations-ca37ea9148dc4fcc9cc632175d311b23 | Cransh (@ccransh), pub 2022-12-03 | **CC-BY 4.0** | glTF/GLB convert | Realistic-mid: MPA 30 SST SMG (eNse7en) + DJMaesen arms | 29,282 / 15,325 / **8** / 12 | 8 clips, 3 materials | Medium | Candidate for compact SMG (HORNET-9-like handling) |
| 5 | **FPS Benelli M4 Animations** — https://sketchfab.com/3d-models/fps-benelli-m4-animations-225a62190f6043ca975eaa2798ab7e2c | Cransh (@ccransh), pub 2023-10-10 | **CC-BY 4.0** | glTF/GLB convert | Realistic-mid: M4 Super 90 by haoliu95 + "Hand With Gloves" by teenjust500 | 45,748 / 23,952 / **8** / 20 | Gloved hands + shotgun rig, 8 clips (shell-loading style reloads likely) | High (45.7k faces, 5 materials) | Good gloved-hand reference; heavy |
| 6 | **FPS animations sniper rifle** — https://sketchfab.com/3d-models/fps-animations-sniper-rifle-c15ae8393d824f5b929e3f69691cdd31 | Cransh (@ccransh), pub 2022-11-05 | **CC-BY 4.0** | glTF/GLB convert | Realistic-mid: sniper rifle by Oleg Anufriev + DJMaesen FP arms | 34,812 / 17,796 / **6** / 12 | 6 clips (names not exposed by API); useful reference for RAPTOR-50 bolt-handle choreography | Medium | Reference for RAPTOR-50 bolt cycle |
| 7 | **Makarov PM FPS animations** — https://sketchfab.com/3d-models/makarov-pm-fps-animations-d02ebd58e3cf44acb7af73e3f156be28 | Cransh (@ccransh), pub 2022-11-26 | **CC-BY 4.0** | glTF/GLB convert | Realistic-mid: Makarov PM (Martin Trafas) + DJMaesen hands | 18,158 / 9,381 / **5** / 10 | 5 clips; description notes "Fixed rig a bit" | Low | Lighter pistol source |
| 8 | **FPS Arms remington (shotgun)** — https://sketchfab.com/3d-models/fps-arms-remington-shotgun-e68ef617fe8a48cca8610d016ffd5881 | Cransh (@ccransh), pub 2022-08-30 | **CC-BY 4.0** | glTF/GLB convert | Realistic-mid: DJMaesen arms + Remington 870 (tris09) | 9,151 / 4,801 / **4** / 13 | 4 clips; description warns "Left arm a bit laggy" on export | Low | Good small download to inspect the Cransh/DJMaesen rig |
| 9 | **M4 – FPS Weapon Animations Pack (v.1)** — https://sketchfab.com/3d-models/m4-fps-weapon-animations-pack-v1-662fc74dda2646cfb48fc610705768ef | BarcodeGames (@barcodegames), pub 2026-09-18 | **CC-BY 4.0** | glTF/GLB convert; FBX likely in archive | "High-quality first-person animations", modern tactical | 14,814 / 8,176 / **5** / 0 textures (4 materials; texture files may be in archive) | **Named clips: Draw, Fire (single), Reload, Reload Empty, Holster** — exactly the set needed for an AR | Low–medium: newest pack, clean clip names; textures may need re-authoring | **Top pick for clip naming/clip list** (also free on Fab: listing `38da8f1e…`) |
| 10 | **Kriss Vector Animated (Free)** — https://sketchfab.com/3d-models/kriss-vector-animated-free-54530c888cfd4ae7aab3c3852b229c7e | BarcodeGames (@barcodegames), pub 2019-12-11 | **CC-BY 4.0** | glTF/GLB convert | Stylised-realistic SMG viewmodel | 12,418 / 7,054 / **4** / 3 | **Clips: Shoot, Reload, Draw, Hide** | Low | Good lightweight benchmark pack |
| 11 | **Pistol 43 Tactical – FPS Animations** — https://sketchfab.com/3d-models/pistol-43-tactical-fps-animations-1a4c9d15818a4522aedbeb70919a17da | Vlasov Daniil (@dan741vlasov), pub 2023-10-13 | **CC-BY 4.0** | glTF/GLB convert | Realistic-mid tactical pistol | 9,341 / 4,984 / **6** / 7 | 6 clips, 3 materials (names not in API) | Low | Good small pistol set |
| 12 | **Animated AKs-74u** — https://sketchfab.com/3d-models/animated-aks-74u-34220aaa62e44b34b7d5ac30701f2b5f | Vlasov Daniil (@dan741vlasov), pub 2022-12-01 | **CC-BY 4.0** (uploader) | glTF/GLB convert | Realistic-mid hands (tigg) + AKS-74U (Millenia) | 20,476 / 10,719 / **7** / 6 | 7 clips. Uploader credits tigg (hands), Millenia (AKS74U), Pavel_Blend (skinning) **from GameBanana** | Medium; **provenance risk** — upstream GameBanana permissions not verified | Use only after checking upstream terms |
| 13 | **Animated pistol** — https://sketchfab.com/3d-models/animated-pistol-bd896167e7ca44f19597d3afe6a8d83f | DJMaesen (@bumstrum), pub 2021-07-25 | **CC-BY 4.0** | glTF/GLB convert | Realistic-mid; 2K maps | 21,947 / 11,155 / **1** / 9 | **One animation with keyed sub-clips:** fire 0–11, reloadA 12–82, firelast 83–94, reloadB 95–175, hide 176–187, ready 187–233, ambient 234–264 | Low: single clip must be split in Blender/NLA | Good for hands+gun authored by one author (clean provenance) |
| 14 | **fps AK animated** — https://sketchfab.com/3d-models/fps-ak-animated-b0b1bae40337449189483f6187cf7af7 | DJMaesen (@bumstrum), pub 2019-07-02 | **CC-BY 4.0** | glTF/GLB convert | Realistic-mid, 2K maps | 22,089 / 11,353 / **1** / 10 | Single animated clip (AK-74), keyed segments | Low–medium | Clean-provenance AK set |
| 15 | **First Person arms** — https://sketchfab.com/3d-models/first-person-arms-e3c42c05b22944e5839deb8e003f0987 | DJMaesen (@bumstrum), pub 2020-11-15 | **CC-BY 4.0** | glTF/GLB + originals | **"rigged low poly first person arms 2k maps"** — the base rig credited by Cransh's AK-74m, pistol, SMG, sniper, Makarov, Remington and rifle-pack uploads | 7,240 / 3,624 / 0 / 4 | Rigged, **no animations**; 1 material, 2K maps | Low: the bones/fingers are the thing to inherit | **Best base hand rig for Path B** |
| 16 | **fps arms** — https://sketchfab.com/3d-models/fps-arms-08ec4403a47645d8ad80633abf13d39d | DJMaesen (@bumstrum), pub 2019-05-14 | **CC-BY 4.0** | glTF/GLB + originals | "low poly rigged fps arms 2k maps specular" (earlier version of #15) | 7,028 / 3,538 / 0 / 5 | Rigged, no animations | Low | Alternative base |
| 17 | **First Person hands rigged** — https://sketchfab.com/3d-models/first-person-hands-rigged-547a45535f0c4fe787948f7a7a6a88db | David Fischer (@davidfischer), pub 2014-11-24 | **CC-BY 4.0** | **.blend + .fbx** (per description) | Bare/rigged FP hands "for shooters or VR" | 8,152 / 4,232 / 0 / 0 textures | Rigged hands, material only, no animations; 2014-era so verify finger bones | Low–medium | CC-BY rig source, needs full glove texturing |
| 18 | **Gloves for fps game** — https://sketchfab.com/3d-models/gloves-for-fps-game-3b321da343714e9597e3e86af8a0a7a6 | bobeer (@bobeer), pub 2020-06-22 | **CC-BY 4.0** | glTF/GLB convert | FP gloves, 1 material, 6 textures | 4,354 / 2,196 / 0 / 6 | "simplest bone rig (no controls, just bones)" — low bone count, check finger coverage | Low | Cheap glove mesh/bone reference |
| 19 | **Free FPS-Hand's** — https://sketchfab.com/3d-models/free-fps-hands-2111009606fa4a07b355413ffa3c74f9 | Askasknot (@Askasknot), pub 2020-02-12 | **CC-BY 4.0** | glTF/GLB convert | Player hands for a cancelled game | 10,224 / 5,300 / **1** / 4 | 1 clip, 3 materials | Low | Backup hand source |
| 20 | **Animated Rifle** — https://sketchfab.com/3d-models/animated-rifle-fabbdb28933b4209a49405a6d7842490 | JUST (@teenjust500), pub 2023-12-26 | **CC-BY 4.0** | glTF/GLB convert | Animated AR rifle (rifle model by AngelicPitFiend); 12 textures, 5 materials | 25,578 / 13,664 / **5** / 12 | Description lists Take, Shoot, Reload, Idle, Watch, Hide (5 animation tracks) | Medium | Backup AR set; check hands included |
| 21 | **fps arms (rigged only)** — https://opengameart.org/content/fps-arms-rigged-only | para (OGA), 2015-03-18 | **CC0** | .blend (per OGA listing) | "crude first attempt", **rig only, no animations**, IK + handle bone + finger curl constraints | n/a | Rigged FPS arms with IK | Medium (needs all animation + likely mesh cleanup) | Only CC0 FP-arm rig found; quality unverified |
| 22 | **Low Poly FPS Rifle and Hands** — https://opengameart.org/content/low-poly-fps-rifle-and-hands | Robin Lamb, 2022-09-30 | **CC0** | .blend, .fbx, .gltf, .obj (zip 162 KB) | **Low-poly** — the style that triggered this request | n/a | One "shoot" animation | Low | Reject: wrong style |

Also seen in the same CC-BY search (not tabled individually): Cransh `P9 Manny FPS Animations` (56,188 faces, 7 clips),
`FPS animations FN 502 Tactical` (28,590, 5), `FPS Saiga animations` (35,786, 5), `FPS animations VSK` (28,449, 7),
`FPS Animations LowPoly MP5` (10,673, 9); Vlasov `STALKER AKS-74 ReAnimation` (9,355, 5), `AKM reload animation`
(20,538, 1); DJMaesen `sniper animated`, `fps animated smg`, `battle rifle animated` (CC-BY-SA — avoid), `animated
pistol #2` (13,589, 1). Profile pages: https://sketchfab.com/ccransh · https://sketchfab.com/bumstrum ·
https://sketchfab.com/barcodegames · https://sketchfab.com/dan741vlasov.

**Note on realism:** the Sketchfab candidates are "modern mobile/indie FPS" quality, not AAA. Cransh's hands are
DJMaesen's ~7k-face arms with 2K textures; weapons are 9k–40k faces. That is a large step up from the current
no-hands procedural gun and is in the PS3-era-and-up range Light Wars sits in, but fingers are sculpted/weighted, not
hero-film quality. Judge them in Blender before committing (see §7 checklist).

### 2.2 Other free / open sources

| Source (URL) | What it offers | Licence | Format | First-person hands + gun animations? | Realism | Verdict |
|---|---|---|---|---|---|---|
| **Mixamo / Adobe** — https://www.mixamo.com/ · FAQ https://helpx.adobe.com/creative-cloud/faq/mixamo-faq.html (page blocks bots; text read via Wayback snapshot 2026-01-05, "Last updated Sep 14, 2021") | Free rigged characters + animation library; auto-rigger | Adobe terms: free with Adobe ID, "royalty free for personal, commercial, and non-profit projects including … video games"; FAQ states "the auto-rigger and animation libraries are for bipedal humanoids only"; raw-asset redistribution not granted by the FAQ (treat as ship-inside-game only, no standalone redistribution) | FBX (+ auto-rig) | **No first-person arms.** Full-body third-person clips only; firearm clips are full-body (exact clip list is **login-gated, not verified** in this pass). Not open source; Adobe ID required per download | Stylised-realistic mocap, not glove-specific | Reference/mocap only; not a Path A source |
| **Quaternius Universal Animation Library** — https://quaternius.com/packs/universalanimationlibrary.html (UAL 2: https://quaternius.com/packs/universalanimationlibrary2.html) | 120+ (UAL) / 130+ (UAL2) animations on a universal humanoid rig | **CC0** (page) | FBX, GLB, Blend | Third-person humanoid (locomotion, gun/combat, emotes) — **no FP arms, no weapon-prop reload choreography** | Low-poly stylised | Reject for hands |
| **Quaternius Animated Guns Pack** — https://quaternius.com/packs/animatedguns.html | 6 animated guns (P90, revolver, pistol, shotgun, sniper), June 2018 | **CC0** | FBX, OBJ, Blend | Gun-only animations, low-poly | Low-poly | Reject (style) |
| **Kenney / KayKit** | Kenney Blaster Kit (already replaced in Real War), KayKit character packs | CC0 | GLB/FBX | Stylised low-poly, no realistic FP arms | Low-poly | Reject (style) |
| **Blender Studio — Rain / Snow rigs** — https://studio.blender.org/characters/rain/v4/ · https://studio.blender.org/characters/snow/v4/ | Production character rigs incl. fingers; "Snow" is a quadruped; "Rain" is a full human character rig | **CC-BY** (page shows "CC-BY … Free"), Blender 5 / Blender 4 | .blend | No FPS clips; full-body rigs usable as finger-rig reference or base for baked FP arms | Realistic | Optional Path B base (heavy for mobile; needs decimation + glove modelling) |
| **MakeHuman / MPFB** (makehumancommunity.org; not re-fetched this pass) | CC0 parametric realistic human base meshes with finger rigs, exportable via Blender add-on | CC0 (assets; project-documented) | .blend / glTF via add-on | No animations | Realistic | Path B option for bare-hand/forearm base; needs glove + rigging |
| **CMU Graphics Lab Motion Capture Database** — http://mocap.cs.cmu.edu/faqs.php | 2,600+ full-body mocap trials | FAQ: "The motion capture data may be copied, modified, or redistributed without permission." | ASF/AMC, BVH | No hand/finger detail, no weapon props; retargeting + hand IK would be needed | Real mocap | Not worth it for hand reloads |
| **Rokoko Motion Library** — https://www.rokoko.com/products/motion-library | Commercial mocap clip library (full body; finger capture needs Smartgloves); occasional free assets | Commercial subscription (page) | FBX/BVH | No verified free FP-arms pack | Real mocap | Skip |
| **Poly Haven** — https://api.polyhaven.com/assets?t=models | 522 CC0 models (props, furniture, nature). No characters, no rigs, no animations. Only tangentially related: `garden_gloves_01`, `bolt_action_rifle_7_62`, `service_pistol` (static props) | CC0 | glTF/FBX/Blend | No | Static, realistic | Irrelevant for hands; optional static prop only |
| **Xonotic** — https://gitlab.com/xonotic/xonotic-data.pk3dir (tree `models/weapons`), licence https://gitlab.com/xonotic/xonotic/-/raw/master/COPYING | `h_<weapon>.iqm` + `h_<weapon>.iqm.framegroups` (hand+weapon viewmodels; verified framegroups for `h_ok_mg`: `fire`, `fire`, `idle`, `reload`; `h_shotgun`: `fire`, `fire2`, `idle`, `reload`; `h_uzi`: `fire`, `fire2`, `idle`, `reload`), plus `v_*.md3` weapon models | **GPLv3 or later** ("All source files … are under the GPL version 3 or any later version") | IQM + framegroups, MD3 | Yes, but frame-group/DarkPlaces clips per weapon (fire/fire2/idle/reload); no finger rigs | 2006–2007 arena-shooter, hand-painted | **Reject**: GPLv3 viral + style mismatch |
| **Tremulous** — https://en.wikipedia.org/wiki/Tremulous | Quake III-engine (MD3) human viewmodels; whether each has a hand mesh **not verified** | Code GPL; "Most of the game media is licensed under the CC BY-SA 2.5" | MD3 | Per-weapon frame animations | PS2-era | Reject: share-alike + style |
| **Red Eclipse** — https://github.com/redeclipse/base · https://en.wikipedia.org/wiki/Red_Eclipse | Arena-shooter viewmodels | Code zlib; content **CC-BY-SA** | engine assets (repo `data/` is separate) | Stylised viewmodels, not verified for finger rigs | Stylised arena | Reject: share-alike + style |
| **Unvanquished** — https://unvanquished.net/ · asset org https://github.com/UnvanquishedAssets (`res-weapons_src.dpkdir`) | Free/open-source FPS/RTS; weapon asset repos exist | **not re-verified this pass** (project is open source; exact asset licence unknown) | dpkdir sources | Not verified | Sci-fi | Unverified; likely copyleft — deprioritise |
| **Ready Player Me / Avaturn / VRM** | RPM docs (`readyplayer.me`, `docs.readyplayer.me`) **did not resolve (DNS)** from this environment on 2026-12-19 — not verified. Avaturn (https://avaturn.me/) is a realistic avatar creator with developer docs; VRM (https://vrm.dev/en/) is an avatar file format | RPM/Avaturn: proprietary service terms (unverified); VRM sample models vary (not verified) | glTF/VRM | Full-body selfie avatars; no FPS arm animations, no tactical gloves | Realistic human, casual | Not a fit; skip |

### 2.3 Paid fallback (Fab — verified via Fab's public search API, starting USD prices on 2026-12-19; product pages not opened)

| Listing (URL) | Starting price | Licences listed | Type | Notes |
|---|---|---|---|---|
| FPS Arms Rigged \| Arms with Root Bones — https://www.fab.com/listings/8dd38546-ab55-4ffc-a558-16bf6c64c506 | **$6.99** | Personal, Professional | FBX 3D model; polygons range reported as 0–1 (meta unreliable); category Characters & Creatures | Cheapest rigged-arms fallback; check finger bones/animations |
| First Person Base Arms Vol. 1 – Skinny Male — https://www.fab.com/listings/66df04fa-c347-489b-a635-5663135ac57c | **$9.99** | Personal, Professional | First-person arms | Base arms for custom work |
| FPS Arms 02 (Rigged) — https://www.fab.com/listings/dd1e0474-3869-48a8-9a90-6681fa4b7e1c | **$12.99** | Personal, Professional | Rigged arms | |
| FPS Arms 01 (Rigged) — https://www.fab.com/listings/78949782-1f94-43a5-bd64-fc120716a711 | **$13.99** | Personal, Professional | Rigged arms | |
| FPS Arms Procedural Animations — https://www.fab.com/listings/61baac5b-3219-4711-9e4b-d5fdc88400e4 | **$16.99** | Personal, Professional | Procedural FP arm animation system | |
| Modular FPS Arms Pack 06 — https://www.fab.com/listings/2782313e-3ebd-4fe6-a3c0-4e5fbc2d3d7c | **$24.99** | Personal, Professional | Modular arms (gloves/arms variants) | |
| Animated First Person Arms Pack — https://www.fab.com/listings/ba65ca6c-1484-4144-b5bb-d7c37516e49b | **$34.99** | Personal, Professional | **Animated** FP arms | Best-value animated candidate |
| Tactical Gun PACK: Pistol, Assault Rifle & SMG with Attachments & FP Animations — https://www.fab.com/listings/5eacefd6-79cf-40a5-924a-7cce66e99838 | **$39.99** | Personal, Professional | Guns + FP animations | |
| Tactical FPS Animation Pack – Assault Rifle — https://www.fab.com/listings/1ae386ab-4a40-4a0f-ac17-621e2d9d1028 | **$59.99** | Personal, Professional | FPS animation pack (rifle) | Highest-priced verified option |

Caveats: prices are "starting at" (Personal tier); Professional tiers cost more (the FPS Arms Rigged listing exposes a
second price tier). Fab's Personal/Professional licence terms and any revenue thresholds were **not read** — check the
product page's licence tab before buying. `FPS Arms Modular Pack` ($55.99) and `M4A1 — FPS Weapon Pack` ($34.99) also
appeared in search. CGTrader/TurboSquid/Sketchfab-Store searches could not be enumerated without a browser; Fab was
the only paid marketplace with a usable public API.

### 2.4 Open-source FPS games — licence verdicts (Wikipedia extracts fetched 2026-12-19)

| Game | Code / media licence | FP hands + reloads? | Verdict |
|---|---|---|---|
| Xonotic | GPLv3+ (code + assets, COPYING) | Yes — `h_*.iqm` frame-group hands, fire/idle/reload | Reject: copyleft + stylised |
| Tremulous | Code GPL; most media **CC BY-SA 2.5** | MD3 viewmodels, per-weapon animations | Reject: share-alike + style |
| Red Eclipse | Code zlib; content **CC BY-SA** | Stylised viewmodels | Reject: share-alike + style |
| Urban Terror | Engine GPL; "game code is closed source and its assets are freeware but not open content" | Yes (realistic-ish gloved arms) | **Reject**: assets not reusable |
| Smokin' Guns | Code GPL; "artwork and other media are licensed under a proprietary non free license" | Western weapons with hands | **Reject** |
| AssaultCube | Engine free; media **CC BY-NC-SA** | Stylised viewmodels | **Reject**: non-commercial |
| Warsow / Warfork | Code GPLv2; media: some CC-BY-SA 4.0, some **CC-BY-ND**, originally proprietary "Warsow Content License" | Cel-shaded viewmodels | **Reject**: ND/mixed |
| Cube 2: Sauerbraten | zlib | Weapons only, no character hands | Irrelevant |
| OpenSpades | GPLv3 | Voxel blocky arms + gun | Reject: style + copyleft |
| OpenArena | GPLv2 | Quake III-derived, stylised; not inspected | Irrelevant |

---

## 3. Licence analysis — public GitHub repo + Android app

| Licence | Commercial app | Modify / convert | Redistribute in public repo | Obligations | Use? |
|---|---|---|---|---|---|
| **CC0 1.0** | Yes | Yes | Yes | None (credit optional) | ✅ Ideal |
| **CC-BY 4.0** (Sketchfab "CC Attribution") | Yes | Yes | Yes | Credit the author(s), link the licence and source, indicate changes (e.g. "retopologised and re-skinned for Real War"); keep credit in `CREDITS.txt`, an in-app licences screen and README | ✅ Primary |
| **CC-BY-SA** | Yes | Yes | Yes, if derivative model also CC-BY-SA | Share-alike applies to the adapted model/rig; cannot keep the adapted asset proprietary | ⚠️ Only if willing to publish the derived model under CC-BY-SA |
| **CC-BY-ND** | Yes | **No** (no derivatives) | Yes unmodified | Can't rig/re-export → unusable | ❌ |
| **CC-BY-NC / NC-SA** | **No** | Yes | Yes | Non-commercial only | ❌ (Play app is commercial even if currently free) |
| **GPLv2/v3** (Xonotic) | Only if whole combined work is GPL-compatible | Yes | Yes | Viral; converting IQM→GLB creates a derivative that must stay GPLv3+ | ❌ for a closed app |
| **Mixamo / Adobe** | Yes, royalty-free per FAQ | Yes | Ship inside the game; **do not redistribute raw FBX/animations as assets** | Adobe account; not open source; FAQ doesn't grant standalone redistribution | ⚠️ Not needed for FP arms |
| **Fab (Personal/Professional)** | Yes within the purchased tier | Yes | Generally no (don't commit purchased source packs to a public repo; commit only the built GLB or keep private) | Read the tier terms (revenue thresholds etc.) — not verified | ⚠️ Paid fallback |

**Attribution risk on Sketchfab.** Every Sketchfab licence is a declaration by the uploader. Cransh's packs are
explicitly derivative: hands by DJMaesen (CC-BY 4.0, clean), weapons by third authors (creationwasteland, doomsentinel,
raimeiyonke, eNse7en, haoliu95, Naches, Bexxie, tris09…). CC-BY allows derivatives to be relicensed under CC-BY, so
declared CC-BY 4.0 on the combined work is normally fine, **but** provenance is unverifiable for us. Lowest-risk
choices are authors who made both hands and gun: **DJMaesen** (`animated pistol`, `fps AK animated`), **BarcodeGames**
(M4 pack, Kriss Vector), or **Path B** (licence only the hands, Real War's own weapons).

**Recommended credit format (example for the CREDITS file / in-app licences):**
`"FPS Arm Rig" by DJMaesen (https://sketchfab.com/bumstrum), licensed CC-BY 4.0 (https://creativecommons.org/licenses/by/4.0/);
modified: re-skinned, re-rigged for Real War, animations replaced.`

---

## 4. Filament 1.71.5 `gltfio` — verified animation & attachment capabilities

Verified against `gltfio-android-1.71.5.aar` / `filament-android-1.71.5.aar` (`javap -public`) and the matching sources:
`https://github.com/google/filament/blob/v1.71.5/android/gltfio-android/src/main/java/com/google/android/filament/gltfio/Animator.java`
(and `FilamentAsset.java`, `FilamentInstance.java`, `AssetLoader.java`, `TransformManager.java`).
Real War already uses `AssetLoader(engine, UbershaderProvider(engine), EntityManager.get())`, `ResourceLoader.loadResources(asset)`
and `scene.addEntities(asset.entities)` in `ui/gl/Stage3D.kt`.

### 4.1 API surface that matters (all present in 1.71.5)

| Class | Method (exact signature) | What it does |
|---|---|---|
| `gltfio.FilamentAsset` | `int getFirstEntityByName(String name)` | "Returns the first entity with the given name, or 0 if none exist." Works for glTF **node names**, including joint/bone nodes and mesh nodes |
| | `int[] getEntities()`, `int[] getEntitiesByName(String)`, `int[] getEntitiesByPrefix(String)`, `int[] getRenderableEntities()`, `int getRoot()`, `Box getBoundingBox()` | `getEntities()`: "one for each glTF node. All of these have a transform component" — so every joint node is a transform entity |
| | `FilamentInstance getInstance()` | Primary instance; **`FilamentAsset` has no `getAnimator()` in 1.71.5** |
| | `String[] getMorphTargetNames(int entity)`, `releaseSourceData()` | Morph targets exist but aren't needed; call `releaseSourceData()` after `loadResources` (current app already does) |
| `gltfio.FilamentInstance` | `Animator getAnimator()` | The animation entry point: `asset.getInstance().getAnimator()` |
| | `int getSkinCount()`, `String[] getSkinNames()`, `int getJointCountAt(int skin)`, `int[] getJointsAt(int skin)`, `void attachSkin(int skin, int entity)`, `detachSkin(int, int)` | One skin can drive several skinned renderables (multiple skinned meshes sharing a skeleton are supported) |
| `gltfio.Animator` | `void applyAnimation(int animationIndex, float time)` | Applies rotation/translation/scale to every node targeted by the glTF animation via `TransformManager` |
| | `void applyCrossFade(int previousAnimIndex, float previousAnimTime, float alpha)` | Built-in 2-clip crossfade; documented order for skinned meshes: `applyAnimation` → `applyCrossFade` → `updateBoneMatrices()` |
| | `void updateBoneMatrices()` | Computes root→node transforms for all bone nodes and pushes them to `RenderableManager.setBonesAsMatrices(...)`; **independent of animation**; must be called after apply/crossfade |
| | `void resetBoneMatrices()` | Identity all bones (T-pose) |
| | `int getAnimationCount()`, `float getAnimationDuration(int)`, `String getAnimationName(int)` | Clip discovery — names come from glTF `animation.name` |
| `gltfio.AssetLoader` | `FilamentAsset createAsset(Buffer)`, `createInstancedAsset(Buffer, FilamentInstance[])`, `createInstance(FilamentAsset)` | Same as today |
| `filament.TransformManager` | `bool hasComponent(int entity)`, `int getInstance(int entity)` | Check / get the `EntityInstance` for an entity |
| | `void setParent(int entityInstance, int newParentEntityInstance)` | **Re-parents using `EntityInstance` ids (`getInstance(...)`), not raw entities**; re-parenting to a descendant is undefined behaviour |
| | `void setTransform(int entityInstance, float[] mat4)` / `double[]`, `float[] getTransform(...)`, `float[] getWorldTransform(...)` | Local/world 4×4; the float overload is 16 floats, no offset variant |
| | `void openLocalTransformTransaction()`, `commitLocalTransformTransaction()` | Batch many local transform writes (faster for deep hierarchies) |
| | `void setAccurateTranslationsEnabled(boolean)` | Use only if the viewmodel lives far from origin (camera-space FP rig does not) |

### 4.2 What that means in practice

- **Skinned animation works out of the box** with the existing `UbershaderProvider` + `ResourceLoader` pipeline.
  `asset.getInstance().getAnimator()` → `applyAnimation(index, seconds)` → `updateBoneMatrices()` each frame, then
  render. `applyAnimation` itself already writes the animated nodes' local transforms, so rigid meshes parented to
  animated joint nodes follow automatically.
- **No additive layering, no bone masks, no IK, no state machine.** `Animator` plays one clip + optional 2-clip
  crossfade. Aiming sway, ADS blend, recoil spring, breathing and camera kick must stay procedural (as today) and be
  applied on a node **not targeted by clips** (see architecture).
- **Attaching a separate rigid model to a hand bone is possible:** load the weapon GLB as its own asset, add its
  entities to the scene, then `tm.setParent(tm.getInstance(weaponRootEntity), tm.getInstance(handBoneEntity))` and set
  the local offset with `tm.setTransform(tm.getInstance(weaponRootEntity), mat4)`. Gotchas: `weaponRootEntity` must be
  the asset's root (`asset.getRoot()` or the single top node) so the whole hierarchy moves; the parent must be the
  **joint node entity** found via `asset.getEntitiesByName("hand_r")`/`getFirstEntityByName` (bone names survive glTF
  export as node names); `applyAnimation` on the arms asset will overwrite any animated joint but never touches the
  attached weapon's local transform; and `setParent` calls should happen once at load, not per frame.
- **glTF limitations / gotchas:** KHR_draco is rejected in `AssetLoader.cpp` 1.71.5 ("not supported"), KTX2 needs a
  BasisU/Ktx2 provider (not in the Java AAR), so stick to the project's existing rule: **no Draco / KTX2 / BasisU /
  meshopt; embedded PNG or JPEG**. `meshopt` buffers are decoded in C++ `ResourceLoader.cpp` but keep the validator
  strict. Morph targets are supported (`getMorphTargetNames`, `RenderableManager.setMorphWeights`) but unnecessary.
  Filament's hard bone-count ceiling per renderable was **not verified** in this pass — treat ≤ 64–80 bones as the
  design budget and load-test early.
- **Multiple skinned meshes sharing one skeleton** are supported (skins are per-instance, not per-mesh); gltfio
  creates one skin per glTF `skin`, and `attachSkin(skinIndex, entity)` can bind an additional mesh entity to it.
  Simplest is still one skinned mesh whose primitives are split by material.

### 4.3 Architecture choice: (a) one skinned GLB with baked clips vs (b) separate rigid parts driven by transforms

| | (a) **Single skinned GLB** — arms + gloves + weapon + mag/bolt as bones, all clips baked as glTF animations | (b) Separate GLBs: skinned arms + rigid existing weapon GLBs attached to bones via `TransformManager` |
|---|---|---|
| Reload choreography (mag out/in, charging handle, bolt, trigger, finger leaving gun) | ✅ Authored together in Blender; mag/bolt are bones or child nodes of the weapon, animated in the same clip; one `Animator` call | ⚠️ Only works if the weapon's sub-parts (mag, bolt/charging handle, trigger, hammer) exist as separately addressable nodes and are re-parented/offset per frame in Kotlin; hands' finger poses must be authored for each weapon separately anyway |
| Reuse of current `mk17_pulse.glb` / `raptor50.glb` / `hornet9.glb` | Weapon mesh can be re-skinned onto a `weapon` bone (weights = 1) or parented as a non-skinned child of `weapon` bone inside the same GLB; its existing materials/textures survive | ✅ No mesh merge needed; just attach |
| ADS / sway / recoil procedural control | Add a non-animated `cmp_root` node above the whole rig (or parent the asset root to a Kotlin transform entity) and set its transform after `applyAnimation()`; ADS = offset/rotation of `cmp_root`, or a baked `ADS` clip crossfaded with `applyCrossFade` | Similar: weapon + arms each need the same parent wrapper so they move together |
| Clip crossfades | `applyCrossFade(prev, prevTime, alpha)` | Same for arms; weapon procedural |
| Number of assets / draw setup | 1 asset, 1 Animator, 1 scene-add | 2+ assets, manual attachment, manual per-frame part animation for mag/bolt |
| Mobile cost | 1 skin, N joints (40–64), 1–3 materials | Arms skin + extra rigid renderables; similar |
| Pipeline work | Blender re-skin + export | Less Blender up front, **more Kotlin runtime work and worse reload realism** |
| **Verdict** | **Recommended** — matches how Light Wars is structured (single FP rig with weapon/mag/bolt/hand bones, baked 60 Hz clips) and needs the least runtime code | Acceptable only for an immediate "hands holding the current gun + fire/idle" spike (attach weapon root to `weapon_r` bone, play arms clips) |

**Recommended runtime shape (conceptual, not implemented):**
1. Load one `viewmodel_<weapon>.glb` with the existing `AssetLoader`/`ResourceLoader`; add entities to the viewmodel scene.
2. `animator = asset.getInstance().getAnimator()`; index clips by `getAnimationName(i)` into `Idle`, `Fire`, `Fire_Empty`, `Reload_Tactical`, `Reload_Empty`, `Draw`, `ADS_In`/`ADS_Out` (names chosen in Blender).
3. Per frame: pick clip + time (state machine already exists in `WeaponViewmodel3D`), call `animator.applyAnimation(idx, t)`; on a transition call `applyAnimation(newIdx, t)` then `applyCrossFade(oldIdx, oldT, alpha)`; then `animator.updateBoneMatrices()`.
4. After that, apply procedural whole-rig offsets (sway/breath/recoil/ADS pull-in) to a wrapper node/entity above the asset root via `TransformManager.setTransform` (use `openLocalTransformTransaction`/`commitLocalTransformTransaction` if many nodes are touched), so they are never overwritten by `applyAnimation`.
5. Muzzle flash / casings / reticle stay 2D overlays as today; fire timing (bolt cycle 133 ms) can come from clip events or be hard-coded constants.

---

## 5. Blender conversion workflow (headless-friendly)

**Tool:** Blender is GPL software but is only a build tool — output GLB is not affected. `download.blender.org/release/`
listed `Blender4.2 … Blender4.5, Blender5.0, Blender5.1, Blender5.2, Blender5.3` on 2026-12-19. Use **4.5 LTS**
(conservative, exporter options documented at
https://docs.blender.org/manual/en/4.5/addons/import_export/scene_gltf2.html) or the latest 5.x
(https://docs.blender.org/manual/en/5.0/addons/import_export/scene_gltf2.html) — pick one and pin it.

**Steps**

1. **Import** FBX/GLB/.blend from the Sketchfab download (`.blend` original preferred if offered, otherwise the
   auto-converted glTF with its `.bin` + textures). Reset unit scale to metres, set fps (30 for gameplay clips, 60 for
   short Fire clips), zero root motion.
2. **Audit the downloaded rig** (see §7 checklist): bone names for fingers, vertex-group count, stray IK/constraint
   helpers, scale on armature, number of materials/images, triangles.
3. **Build one armature** to the Real War convention, e.g. `root` → `cmp_root` (non-animated control wrapper optional)
   → `weapon` (gun bone; children `mag`, `mag_round`, `bolt`, `charging_handle`, `trigger`, `hammer`, `scope`) +
   `hand_r`, `hand_l` → `forearm_r/l` → 15 finger bones per hand (thumb 2–3, index/middle/ring/pinky 3 each). Target
   **40–45 deform bones**, max **64–80**.
4. **Merge meshes:** arms/gloves + weapon (+ magazine, bolt if they move separately) in one scene; join arms into one
   mesh (1–3 material slots) and assign weapon vertices 100 % to `weapon`, magazine to `mag`, etc. Delete faces never
   visible in first person (back of arms, stock interior) to save triangles.
5. **Skin weights:** max **4 influences per vertex** (glTF default; in Blender use Weights ▸ Limit Total = 4 then
   Normalize All). No shape keys. Check finger weights by posing.
6. **Animate** as separate Actions with **Fake User** on, named for glTF animation names (`Idle`, `Fire`, `Fire_Empty`,
   `Reload_Tactical`, `Reload_Empty`, `Draw`, `ADS_In`…). IK/control rigs are fine — the exporter samples and bakes
   per frame, and "Export Deformation Bones Only" removes controllers. Ensure the last frame of `Idle` equals the
   first frame of every clip start pose so crossfades are clean.
7. **Export glTF 2.0**:
   - Editor: File ▸ Export ▸ glTF 2.0; Format **glTF Binary (.glb)**; Include: Selected Objects, no cameras/lights.
   - Manual option names verified in the 5.0 exporter docs: **Animation mode** `Actions` (default; one glTF animation
     per action) — alternatives `Active Actions merged`, `NLA Tracks`, `Scene` (use `NLA Tracks` if you want explicit
     ordered strips); **Export all Armature Actions** on; **Always Sample Animations** on; **Sampling Rate** 1;
     **Bone Influences**: 4 (the manual warns values other than 4 or 8 can render incorrectly — do not enable
     "Include All Bone Influences"); **Export Deformation Bones Only** on.
   - **Compression off** (no Draco), no KTX2/BasisU, textures embedded (PNG/JPEG) or keep the project's
     embedded-PNG policy; materials export as `pbrMetallicRoughness`; only extension allowed is
     `KHR_materials_emissive_strength` (already proven in Real War).
   - Triangulate faces beforehand (Triangulate modifier applied) so triangle counts and weights are deterministic.
   - Normals: export custom normals; tangents only if a normal map is used (gltfio computes them via
     `ResourceLoader` if absent; exporting MikkTSpace tangents is safer).
8. **Headless command** (CI-friendly, after the .blend is prepared):
   ```sh
   blender -b viewmodel.blend --python-exit-code 1 --python tools/viewmodel/export_glb.py
   # inside export_glb.py: bpy.ops.export_scene.gltf(filepath=..., export_format='GLB',
   #   export_animations=True, export_animation_mode='ACTIONS', export_nla_strips_merged_animation_name='',
   #   export_force_sampling=True, export_def_bones=True, export_skins=True, export_all_influences=False,
   #   export_draco_mesh_compression_enable=False, export_apply=False, export_yup=True)
   ```
   (Property names above follow the 5.0 manual wording; verify against `bpy.ops.export_scene.gltf` in the pinned
   Blender version before relying on them in CI.)
9. **Validate:** extend `tools/ui3d/validate_glb.py` (currently checks the static weapons) or run Khronos
   `gltf-validator` / `gltf-transform inspect`: confirm one skin, ≤ 4 joints/vertex, `animations[].name`, no external
   URIs, no disallowed extensions, buffer size, triangle counts. Then load in a throwaway Filament spike and log
   `getInstance().getAnimator().getAnimationName(i)` and `getAnimationDuration(i)`.
10. **In-app wiring (later, not this pass):** `WeaponViewmodel3D` currently renders one procedural GLB per weapon;
    the animated model would replace it per weapon or per weapon family, keeping existing recoil/ADS/sway code as the
    procedural wrapper layer.

---

## 6. Mobile performance budgets (engineering targets, not measured on device)

| Budget item | Recommended target | Reference points |
|---|---|---|
| Triangles (whole viewmodel) | **18k–30k** total | Real War guns today: 11.2k / 11.7k / 17.2k tris. Sketchfab packs: 9.2k–45.7k faces incl. gun+arms (Cransh rifle pack 26.7k; Benelli 45.7k; Barcode M4 14.8k) |
| Weapon vs hands | Weapon ≤ 12–15k; gloves+forearms ≤ 4–7k each | DJMaesen arms 7.0–7.2k faces; Benelli gloved hands mesh by teenjust500 unmeasured |
| Bones per skin | **40–45** ideal, ≤ 64 hard target, never > 80 | 30 finger bones + 2 hand + 2 forearm + weapon + mag + bolt + trigger + hammer + root |
| Weights | 4 per vertex, uint8/uint16 joints | glTF default; Filament expects 4 |
| Materials / primitives | 1–3 (arms, glove, weapon; or one texture atlas) | Current guns use 9–12 materials each — reduce for the merged viewmodel |
| Textures | 1 atlas: baseColor 2048² sRGB + ORM/MR 1024–2048² linear + normal 1024–2048²; PNG/JPEG embedded | 2048² RGBA8 = 16.8 MB (+mips ≈ 22 MB); 1024² ≈ 4.2 MB (+mips 5.6 MB). Three 2K maps ≈ 66 MB GPU memory — 1K normal brings it to ~50 MB; keep total viewmodel GPU texture memory ≤ 50–60 MB |
| GLB size | 1.5–4 MB (texture-dominated) | Current guns 0.6–0.8 MB |
| Animation data | 30 Hz sampling for Idle/ADS/Draw/Reload, 60 Hz only for Fire-type clips; ≤ 8 clips ≈ 0.3–1 MB | 64 joints × 40 B/frame (R+T+S) × 30 Hz × 1 s ≈ 77 KB per second of clip. Light Wars used 60 Hz with ~200 streamed curves per reload |
| Per-frame CPU | 1 `applyAnimation` + optional `updateBoneMatrices` + 1 wrapper `setTransform` | 64 bones × 64 B = 4 KB bone upload per frame — negligible |
| Fill / shading | Viewmodel covers ~25–35 % of 2376×1080; transparent full-screen Filament layer already exists | Keep no shadows on viewmodel if possible; one directional + studio IBL as today |
| 60 fps feasibility | Yes on mid-range Android (Filament stage already runs at 60 on device); risk is texture memory + wrong material count, not skinning | Verify on the OnePlus CPH2585 with the real GLB |

---

## 7. What to get next (concrete download list) + first-download QA

All Sketchfab items: open the URL, log in with a free account, click **Download 3D Model** → choose **glTF/GLB**
(or the original `.blend`/`.fbx` when listed). Record the licence text shown on the download dialog at that moment
(it is the legally binding snapshot) and log author/title/URL in `app/src/main/assets/models3d/CREDITS.txt` and an
in-app licences screen. Do **not** download Light Wars assets; nothing here comes from Light Wars.

**Wave 1 — inspect in Blender (free, CC-BY 4.0, ~1 hour):**
1. **Animated FPS hands (rifle animation pack)** — Cransh —
   https://sketchfab.com/3d-models/animated-fps-hands-rifle-animation-pack-5f2d0ed780a94724b36ab505f7564057
   → list the 8 clip names/durations; check finger bones; check the "glitchy rifle vertices" note.
2. **M4 – FPS Weapon Animations Pack (v.1)** — BarcodeGames —
   https://sketchfab.com/3d-models/m4-fps-weapon-animations-pack-v1-662fc74dda2646cfb48fc610705768ef
   → clips Draw / Fire / Reload / Reload Empty / Holster; check whether hands are included and whether textures
   ship in the archive.
3. **First Person arms** — DJMaesen (rig only) —
   https://sketchfab.com/3d-models/first-person-arms-e3c42c05b22944e5839deb8e003f0987
   → bone names, vertex counts, UV maps; this is the fallback base rig for Path B.

**Wave 2 — more clips / variety:**
4. FPS AK-74m animations — Cransh — https://sketchfab.com/3d-models/fps-ak-74m-animations-94be8385c402474cacd39bc096c6ca14
5. FPS pistol animations — Cransh — https://sketchfab.com/3d-models/fps-pistol-animations-0d7a343dcb6f401197a73c91aee93f6d
6. Animated pistol (single clip with keyed segments) — DJMaesen — https://sketchfab.com/3d-models/animated-pistol-bd896167e7ca44f19597d3afe6a8d83f
7. FPS Benelli M4 Animations (gloved hands) — Cransh — https://sketchfab.com/3d-models/fps-benelli-m4-animations-225a62190f6043ca975eaa2798ab7e2c
8. Kriss Vector Animated (Free) — BarcodeGames — https://sketchfab.com/3d-models/kriss-vector-animated-free-54530c888cfd4ae7aab3c3852b229c7e
9. FPS animations sniper rifle — Cransh — https://sketchfab.com/3d-models/fps-animations-sniper-rifle-c15ae8393d824f5b929e3f69691cdd31
10. First Person hands rigged — David Fischer — https://sketchfab.com/3d-models/first-person-hands-rigged-547a45535f0c4fe787948f7a7a6a88db
11. (only if needed) PIstol 43 Tactical — https://sketchfab.com/3d-models/pistol-43-tactical-fps-animations-1a4c9d15818a4522aedbeb70919a17da · Gloves for fps game — https://sketchfab.com/3d-models/gloves-for-fps-game-3b321da343714e9597e3e86af8a0a7a6
12. OpenGameArt CC0 rig-only fallback (no login): https://opengameart.org/content/fps-arms-rigged-only

**QA checklist for each download (15 min in Blender):** clip names + durations in the Action/NLA editor; every finger
has bones and weights; armature scale = 1; triangle count (`Scene Statistics`); materials/images count; max influences
per vertex ≤ 4 (Weights ▸ Limit Total preview or glTF export log); does the gun share the same armature as the arms;
any "glitchy vertices"/lag notes from the uploader reproduced?; first/last frames of loops; export a test GLB and
inspect with `gltf-transform inspect` or a small Python GLB parser.

**If nothing clears QA (or licence provenance is rejected): custom-build specification**
- **Base:** DJMaesen `first-person-arms` (CC-BY 4.0) or David Fischer hands (CC-BY 4.0) or MakeHuman CC0 forearms;
  add a tactical glove shell (knuckle pad, wrist strap, seams) and PBR 1K–2K textures (baseColor / ORM / normal).
- **Rig (≈ 42 deform bones):** `root`, `weapon`, `mag`, `bolt`, `charging_handle`, `trigger`, `hammer`, `hand_r`,
  `hand_l`, `forearm_r`, `forearm_l`, 15 finger bones per hand (thumb 3, index 3, middle 3, ring 3, pinky 3).
- **Clips (seconds, in-place, start/end on Idle pose):** `Idle` 2–4 s loop (breathing); `ADS_In` / `ADS_Out` 0.15–0.25 s
  (or procedural); `Fire` 0.25–0.67 s (bolt blowback peak ~35 ms, back by ~130 ms, triggers/hammer reset, hands
  absorb recoil); `Fire_Empty` (bolt cycles, trigger stays, no hammer reset); `Reload_Tactical` ~1.8–3.5 s (left hand
  leaves support → mag release → mag out → fresh mag in → seat/palm tap → back to support); `Reload_Empty` ~2.1–4.2 s
  (adds bolt/charging-handle rack, optional mag drop to ground); `Draw` 0.4–0.85 s (weapon rises from low-ready, left
  hand joins). Tactical vs empty may share timing scaled to each weapon's `reloadMs` (MK-17 1400 ms, RAPTOR 1800 ms,
  HORNET 1200 ms in current `Weapons.kt` — note these are shorter than Light Wars' pre-speed clips, so author to the
  gameplay timing or speed up playback).
- **Per weapon:** one GLB per weapon family (3 now), sharing the arm rig; magazine/bolt meshes re-parented to their
  bones from the current procedural GLBs.
- **Deliverable:** `app/src/main/assets/models3d/viewmodel_<weapon>.glb` + textures embedded, validated like §5.

---

## 8. What could not be verified / open questions

- **Sketchfab downloads themselves** (file contents, actual clip names, rig quality, whether `.blend` originals exist):
  login-gated (401 verified). Faces/verts/clip counts come from the public API; descriptions are the uploaders'.
- **Mixamo clip inventory** (which rifle/pistol/reload clips exist): the Mixamo web app is login-gated and its pages
  are a SPA; only the FAQ text (via Wayback) and service facts were verified. Treat Mixamo as third-person only.
- **Fab product licences/thresholds, full descriptions, file formats:** only search-level data (title, price,
  licence names) was read; product pages were not fetched.
- **Ready Player Me / Avaturn / VRM sample licences:** RPM domains did not resolve; Avaturn/VRM were not assessed
  in depth (they are full-body avatar services, not FPS arm sources).
- **MakeHuman CC0 claim** comes from prior knowledge of the project; its FAQ URLs 404'd / reset in this pass.
- **Tremulous/Red Eclipse/Unvanquished viewmodel hand contents** were not inspected file-by-file (only Xonotic's
  framegroups were). Their licences already exclude them from a closed app.
- **Filament max bones per skin**, real GPU memory/perf of the merged viewmodel, and actual device 60 fps were not
  measured; the budgets in §6 are targets.
- **FOSSA-style provenance** of Sketchfab derivative packs (third-party weapons from GameBanana etc.) cannot be
  proven by us.

---

## 9. Sources (all accessed 2026-12-19)

- Sketchfab Data API v3: `https://api.sketchfab.com/v3/search`, `https://api.sketchfab.com/v3/models/{uid}`,
  `https://api.sketchfab.com/v3/licenses`, `https://api.sketchfab.com/v3/models/{uid}/download` (401 without auth).
  Model URLs are in §2.1 and §7.
- Fab public search: `https://www.fab.com/i/listings/search?q=…&currency=USD`; listing URLs in §2.3.
- Adobe Mixamo FAQ: https://helpx.adobe.com/creative-cloud/faq/mixamo-faq.html (direct fetch 403; text via
  `https://web.archive.org/web/20260105134624id_/https://helpx.adobe.com/creative-cloud/faq/mixamo-faq.html`).
- Quaternius: https://quaternius.com/packs/universalanimationlibrary.html ·
  https://quaternius.com/packs/universalanimationlibrary2.html · https://quaternius.com/packs/animatedguns.html
- OpenGameArt: https://opengameart.org/content/fps-arms-rigged-only · https://opengameart.org/content/low-poly-fps-rifle-and-hands
  (also checked `/content/fantasy-fps-hands`, `/content/first-person-pistol`, `/content/public-domain-first-person-pistols`,
  `/content/low-poly-arms-rigged` — 2D sprites or low-poly)
- Poly Haven API: https://api.polyhaven.com/assets?t=models
- Xonotic: https://gitlab.com/xonotic/xonotic/-/raw/master/COPYING · https://gitlab.com/xonotic/xonotic-data.pk3dir
  (tree `models/weapons`; `h_ok_mg.iqm.framegroups`, `h_shotgun.iqm.framegroups`, `h_ok_shotgun.iqm.framegroups`,
  `h_uzi.iqm.framegroups`)
- Wikipedia: https://en.wikipedia.org/wiki/Tremulous · /wiki/Red_Eclipse · /wiki/Warsow_(video_game) · /wiki/Urban_Terror ·
  /wiki/Smokin%27_Guns · /wiki/AssaultCube · /wiki/Xonotic
- Blender: https://download.blender.org/release/ · https://docs.blender.org/manual/en/4.5/addons/import_export/scene_gltf2.html ·
  https://docs.blender.org/manual/en/5.0/addons/import_export/scene_gltf2.html
- Blender Studio: https://studio.blender.org/characters/rain/v4/ · https://studio.blender.org/characters/snow/v4/
- CMU mocap: http://mocap.cs.cmu.edu/faqs.php · Rokoko: https://www.rokoko.com/products/motion-library ·
  Avaturn: https://avaturn.me/ · VRM: https://vrm.dev/en/ (RPM domains did not resolve)
- Filament 1.71.5: Maven Central `gltfio-android-1.71.5.aar`, `filament-android-1.71.5.aar`
  (`https://repo1.maven.org/maven2/com/google/android/filament/gltfio-android/1.71.5/`) inspected with `javap`;
  sources at https://github.com/google/filament/tree/v1.71.5 (Animator.java, FilamentAsset.java, FilamentInstance.java,
  AssetLoader.java, TransformManager.java, libs/gltfio/src/AssetLoader.cpp, libs/gltfio/src/ResourceLoader.cpp)
- Local: `reverse-engineering/lightwars/motion/analysis/asset_findings.json`, `docs/LIGHT_WARS_GUN_MOTION_SPEC.md` §11,
  `docs/GUN_VISUALS_IMPLEMENTATION.md`, `docs/ASSETS.md`, `app/src/main/java/com/realwar/app/ui/gl/Stage3D.kt`
