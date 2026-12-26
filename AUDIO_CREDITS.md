# Audio credits

Every sound in `app/src/main/res/raw/` added by the combat overhaul (127 files) comes from the sources below. **All of them are CC0 1.0** (public-domain dedication); the license was read on each source page before download. CC0 needs no attribution; authors are credited anyway. No audio was taken from any commercial game.

Processing for every file (reproducible with `tools/audio/build_combat_audio.py`; per-file details in `docs/audio_manifest.json`): decoded to mono 48 kHz, onset-sliced to a single event, high-pass (and for some, low-pass) filtered, short fades, RMS-normalized per category with a -1 dBFS peak ceiling, encoded as OGG Vorbis q5. No extreme pitch shifting.

Freesound files were taken from the site's public HQ MP3 previews of CC0 uploads (the original WAVs need a login).

Original repo sounds are not covered here. `ui_tap`, `respawn`, `match_start`, `match_end` and `cooling_alert` are still played unchanged; `laser_shot`, `hit_confirm`, `hit_blocked`, `elimination` and `damage` were removed in the stabilization pass (unreferenced; replaced by the files below).

## Sources

| Source | Author(s) | License | Link |
|---|---|---|---|
| The Free Firearm Sound Library — Prepared SFX Library | Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney | CC0 1.0 (public domain dedication) | https://opengameart.org/content/the-free-firearm-sound-library |
| Rifle-or-shotgun-reload.wav (Freesound #432141) | MaximBomba | CC0 1.0 (public domain dedication) | https://freesound.org/s/432141/ |
| PistolReloadSound.wav (Freesound #432139) | MaximBomba | CC0 1.0 (public domain dedication) | https://freesound.org/s/432139/ |
| Gun reload sounds | SpringySpringo | CC0 1.0 (public domain dedication) | https://opengameart.org/content/gun-reload-sounds |
| Handgun Reload Sound Effect | zer0_sol | CC0 1.0 (public domain dedication) | https://opengameart.org/content/handgun-reload-sound-effect |
| Mag reload (Freesound #363167) | SamsterBirdies | CC0 1.0 (public domain dedication) | https://freesound.org/s/363167/ |
| Pulling and Releasing Barrett M82A1 Charging Handle to Load Round 2 (Freesound #855599) | qubodup | CC0 1.0 (public domain dedication) | https://freesound.org/s/855599/ |
| .30 Shell Bouncing (Freesound #205126) | Danwardvs | CC0 1.0 (public domain dedication) | https://freesound.org/s/205126/ |
| Gun Reload Sound Effects | BMacZero | CC0 1.0 (public domain dedication) | https://opengameart.org/content/gun-reload-sound-effects |
| Shotgun Reload Sound effects | zer0_sol | CC0 1.0 (public domain dedication) | https://opengameart.org/content/shotgun-reload-sound-effects |
| shotgun_rack.wav (Freesound #351226) | Pacifici | CC0 1.0 (public domain dedication) | https://freesound.org/s/351226/ |
| Equipment Clicks II | LFA | CC0 1.0 (public domain dedication) | https://opengameart.org/content/equipment-clicks-ii |
| equipment clicks III | LFA | CC0 1.0 (public domain dedication) | https://opengameart.org/content/equipment-clicks-iii |
| GunSLide.wav (Freesound #155174) | RazzDaSpazz | CC0 1.0 (public domain dedication) | https://freesound.org/s/155174/ |
| 2 Gun Reloads | StarNinjas | CC0 1.0 (public domain dedication) | https://opengameart.org/content/2-gun-reloads |
| Bouncing Shell Casings (Various Sizes) (Freesound #318964) | GryffDavid | CC0 1.0 (public domain dedication) | https://freesound.org/s/318964/ |
| Shotgun shell ejection.aif (Freesound #147261) | JohnDelayniKIng | CC0 1.0 (public domain dedication) | https://freesound.org/s/147261/ |
| 75 CC0 breaking / falling / hit sfx | rubberduck | CC0 1.0 (public domain dedication) | https://opengameart.org/content/75-cc0-breaking-falling-hit-sfx |
| Impact | qubodup | CC0 1.0 (public domain dedication) | https://opengameart.org/content/impact |
| Concrete Hit 2 (Freesound #321478) | dslrguide | CC0 1.0 (public domain dedication) | https://freesound.org/s/321478/ |
| hit - glass - window 01.wav (Freesound #406261) | Anthousai | CC0 1.0 (public domain dedication) | https://freesound.org/s/406261/ |
| Foley_Rocks_Stones_Impacts_Mono.wav (Freesound #567701) | Nox_Sound | CC0 1.0 (public domain dedication) | https://freesound.org/s/567701/ |
| Metal Impact Sounds | BMacZero | CC0 1.0 (public domain dedication) | https://opengameart.org/content/metal-impact-sounds |
| Shield Hit 2 (Freesound #138489) | JustInvoke | CC0 1.0 (public domain dedication) | https://freesound.org/s/138489/ |
| Ship_Hit_Shields.wav (Freesound #350602) | Lambich | CC0 1.0 (public domain dedication) | https://freesound.org/s/350602/ |
| scifi hit thing 2.wav (Freesound #478809) | IanStarGem | CC0 1.0 (public domain dedication) | https://freesound.org/s/478809/ |

## Files

| Asset | Source | Source file | Modifications |
|---|---|---|---|
| `wf_vx9_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Walther PPQ/X_39P.wav` | shot #1 @1.40s, 0.85s, mono 48k, rms -12 dB, highpass 60 Hz |
| `wf_vx9_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Walther PPQ/X_31P.wav` | shot #2 @1.08s, 0.85s, mono 48k, rms -12 dB, highpass 60 Hz |
| `wf_vx9_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Walther PPQ/X_39P.wav` | shot #3 @6.43s, 0.85s, mono 48k, rms -12 dB, highpass 60 Hz |
| `wf_vx9_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Walther PPQ/X_39P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_bravo45_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `1911/A_42P.wav` | shot #1 @0.94s, 0.95s, mono 48k, rms -11 dB, highpass 50 Hz |
| `wf_bravo45_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `1911/A_34P.wav` | shot #2 @1.53s, 0.95s, mono 48k, rms -11 dB, highpass 50 Hz |
| `wf_bravo45_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `1911/A_42P.wav` | shot #3 @5.00s, 0.95s, mono 48k, rms -11 dB, highpass 50 Hz |
| `wf_bravo45_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `1911/A_42P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_kodiak_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Smith & Wesson 642/V_27P.wav` | shot #1 @0.80s, 1.25s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_kodiak_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Smith & Wesson 642/V_22P.wav` | shot #2 @0.67s, 1.25s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_kodiak_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Smith & Wesson 642/V_27P.wav` | shot #3 @6.21s, 1.25s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_kodiak_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Smith & Wesson 642/V_27P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_vespa_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Carl Gustav M45/G_31P.wav` | shot #1 @0.30s, 0.45s, mono 48k, rms -12 dB, highpass 60 Hz |
| `wf_vespa_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Carl Gustav M45/G_20P.wav` | shot #2 @0.34s, 0.45s, mono 48k, rms -12 dB, highpass 60 Hz |
| `wf_vespa_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Carl Gustav M45/G_31P.wav` | shot #3 @3.50s, 0.45s, mono 48k, rms -12 dB, highpass 60 Hz |
| `wf_vespa_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Carl Gustav M45/G_31P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_warden_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Ruger Mark III/R_35P.wav` | shot #1 @0.47s, 0.4s, mono 48k, rms -17 dB, lowpass 2600 Hz, highpass 80 Hz |
| `wf_warden_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Ruger Mark III/R_30P.wav` | shot #2 @0.45s, 0.4s, mono 48k, rms -17 dB, lowpass 2600 Hz, highpass 80 Hz |
| `wf_warden_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Ruger Mark III/R_35P.wav` | shot #3 @4.47s, 0.4s, mono 48k, rms -17 dB, lowpass 2600 Hz, highpass 80 Hz |
| `wf_warden_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Ruger Mark III/R_35P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_hornet_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `PPSh/P_30P.wav` | shot #1 @0.96s, 0.5s, mono 48k, rms -12 dB, highpass 60 Hz |
| `wf_hornet_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `PPSh/P_30P.wav` | shot #2 @4.38s, 0.5s, mono 48k, rms -12 dB, highpass 60 Hz |
| `wf_hornet_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `PPSh/P_30P.wav` | shot #3 @8.23s, 0.5s, mono 48k, rms -12 dB, highpass 60 Hz |
| `wf_hornet_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `PPSh/P_30P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_mk17_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `SKS/U_14P.wav` | shot #1 @3.57s, 0.9s, mono 48k, rms -11 dB, highpass 45 Hz |
| `wf_mk17_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `SKS/U_19P.wav` | shot #2 @2.60s, 0.9s, mono 48k, rms -11 dB, highpass 45 Hz |
| `wf_mk17_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `SKS/U_14P.wav` | shot #3 @6.75s, 0.9s, mono 48k, rms -11 dB, highpass 45 Hz |
| `wf_mk17_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `SKS/U_14P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_ar556_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `AR-15/D_32P.wav` | shot #1 @0.69s, 0.55s, mono 48k, rms -11 dB, highpass 50 Hz |
| `wf_ar556_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `AR-15/D_24P.wav` | shot #2 @0.54s, 0.55s, mono 48k, rms -11 dB, highpass 50 Hz |
| `wf_ar556_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `AR-15/D_32P.wav` | shot #3 @5.64s, 0.55s, mono 48k, rms -11 dB, highpass 50 Hz |
| `wf_ar556_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `AR-15/D_32P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_kestrel_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `AK-47/C_28P.wav` | shot #1 @0.60s, 0.55s, mono 48k, rms -11 dB, highpass 50 Hz |
| `wf_kestrel_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `AK-47/C_31P.wav` | shot #2 @0.33s, 0.55s, mono 48k, rms -11 dB, highpass 50 Hz |
| `wf_kestrel_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `AK-47/C_28P.wav` | shot #3 @3.25s, 0.55s, mono 48k, rms -11 dB, highpass 50 Hz |
| `wf_kestrel_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `AK-47/C_28P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_talon_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `1917/B_24P.wav` | shot #1 @1.30s, 0.75s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_talon_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `1917/B_16P.wav` | shot #2 @0.60s, 0.75s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_talon_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `1917/B_24P.wav` | shot #3 @6.72s, 0.75s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_talon_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `1917/B_24P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_anvil_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Mosin Nagant/M_21P.wav` | shot #1 @1.02s, 0.55s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_anvil_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Mosin Nagant/M_26P.wav` | shot #2 @1.13s, 0.55s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_anvil_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Mosin Nagant/M_21P.wav` | shot #3 @5.01s, 0.55s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_anvil_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Mosin Nagant/M_21P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_sentinel_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Savage 10 .300 Blackout/T_27P.wav` | shot #1 @0.94s, 1.3s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_sentinel_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Savage 10 .300 Blackout/T_17P.wav` | shot #2 @0.85s, 1.3s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_sentinel_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Savage 10 .300 Blackout/T_27P.wav` | shot #3 @4.96s, 1.3s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_sentinel_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Savage 10 .300 Blackout/T_27P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_raptor_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Tikka/W_29P.wav` | shot #1 @0.57s, 1.7s, mono 48k, rms -9 dB, highpass 35 Hz |
| `wf_raptor_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Tikka/W_24P.wav` | shot #2 @0.74s, 1.7s, mono 48k, rms -9 dB, highpass 35 Hz |
| `wf_raptor_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Tikka/W_29P.wav` | shot #3 @5.66s, 1.7s, mono 48k, rms -9 dB, highpass 35 Hz |
| `wf_raptor_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Tikka/W_29P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_hammer12_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Nova/O_21P.wav` | shot #1 @0.42s, 1.25s, mono 48k, rms -9 dB, highpass 35 Hz |
| `wf_hammer12_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Nova/O_17P.wav` | shot #2 @0.69s, 1.25s, mono 48k, rms -9 dB, highpass 35 Hz |
| `wf_hammer12_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Nova/O_21P.wav` | shot #3 @3.46s, 1.25s, mono 48k, rms -9 dB, highpass 35 Hz |
| `wf_hammer12_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Nova/O_21P.wav` | reflection tail 0.10-1.50 s after shot |
| `wf_breacher_1.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `CD/H_21P.wav` | shot #1 @0.46s, 0.9s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_breacher_2.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `CD/H_16P.wav` | shot #2 @0.60s, 0.9s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_breacher_3.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `Model 12/K_22P.wav` | shot #3 @0.83s, 0.9s, mono 48k, rms -10 dB, highpass 40 Hz |
| `wf_breacher_tail.ogg` | The Free Firearm Sound Library — Prepared SFX Library (Ben Jaszczak, Brian Nelson, Kevin Heras, Matthew Nanney) | `CD/H_21P.wav` | reflection tail 0.10-1.50 s after shot |
| `rl_rifle_out.ogg` | Rifle-or-shotgun-reload.wav (Freesound #432141) (MaximBomba) | `fs_432141.mp3` | cut 0.00-0.58s |
| `rl_rifle_in.ogg` | Rifle-or-shotgun-reload.wav (Freesound #432141) (MaximBomba) | `fs_432141.mp3` | cut 0.63-1.26s |
| `rl_rifle_chamber.ogg` | Rifle-or-shotgun-reload.wav (Freesound #432141) (MaximBomba) | `fs_432141.mp3` | cut 1.29-2.20s |
| `rl_pistol_out.ogg` | PistolReloadSound.wav (Freesound #432139) (MaximBomba) | `fs_432139.mp3` | cut 0.00-0.56s |
| `rl_pistol_in.ogg` | PistolReloadSound.wav (Freesound #432139) (MaximBomba) | `fs_432139.mp3` | cut 0.58-1.05s |
| `rl_pistol_chamber.ogg` | PistolReloadSound.wav (Freesound #432139) (MaximBomba) | `fs_432139.mp3` | cut 1.07-1.90s |
| `rl_smg_out.ogg` | Gun reload sounds (SpringySpringo) | `gunreload1.wav` | cut 0.10-1.20s |
| `rl_smg_in.ogg` | Gun reload sounds (SpringySpringo) | `gunreload1.wav` | cut 1.24-1.58s |
| `rl_smg_chamber.ogg` | Handgun Reload Sound Effect (zer0_sol) | `reload.wav` | cut 1.02-1.59s |
| `rl_heavy_out.ogg` | Mag reload (Freesound #363167) (SamsterBirdies) | `fs_363167.mp3` | cut 0.30-1.40s |
| `rl_heavy_in.ogg` | Gun reload sounds (SpringySpringo) | `assaultriflereload1_0.wav` | cut 0.20-0.98s |
| `rl_heavy_chamber.ogg` | Pulling and Releasing Barrett M82A1 Charging Handle to Load Round 2 (Freesound #855599) (qubodup) | `fs_855599.mp3` | cut 0.00-0.86s |
| `rl_rev_out.ogg` | .30 Shell Bouncing (Freesound #205126) (Danwardvs) | `fs_205126.mp3` | cut 0.40-1.50s |
| `rl_rev_in.ogg` | Gun Reload Sound Effects (BMacZero) | `clipload1.wav` | cut 0.06-0.26s |
| `rl_rev_chamber.ogg` | Gun Reload Sound Effects (BMacZero) | `clipload2.wav` | cut 0.04-0.21s |
| `rl_shell_1.ogg` | Shotgun Reload Sound effects (zer0_sol) | `shotgunsounds/ShotgunSounds/4 Shell Reload.mp3` | cut 0.02-0.95s |
| `rl_shell_2.ogg` | Shotgun Reload Sound effects (zer0_sol) | `shotgunsounds/ShotgunSounds/4 Shell Reload.mp3` | cut 1.10-2.05s |
| `rl_shell_3.ogg` | Shotgun Reload Sound effects (zer0_sol) | `shotgunsounds/ShotgunSounds/4 Shell Reload.mp3` | cut 2.16-3.10s |
| `mech_pump_1.ogg` | Shotgun Reload Sound effects (zer0_sol) | `shotgunsounds/ShotgunSounds/Rack.mp3` | cut 0.55-1.13s |
| `mech_pump_2.ogg` | shotgun_rack.wav (Freesound #351226) (Pacifici) | `fs_351226.mp3` | cut 0.25-1.05s |
| `rl_start_cloth.ogg` | Equipment Clicks II (LFA) | `equipmentclicks.wav` | cut 1.02-1.40s |
| `dry_click_1.ogg` | equipment clicks III (LFA) | `equipment_clicks3.wav` | cut 0.19-0.33s, highpass 300 |
| `dry_click_2.ogg` | equipment clicks III (LFA) | `equipment_clicks3.wav` | cut 0.87-1.01s, highpass 300 |
| `dry_click_3.ogg` | equipment clicks III (LFA) | `equipment_clicks3.wav` | cut 1.46-1.58s, highpass 300 |
| `equip_pistol.ogg` | GunSLide.wav (Freesound #155174) (RazzDaSpazz) | `fs_155174.mp3` | cut 0.08-0.41s |
| `equip_rifle.ogg` | 2 Gun Reloads (StarNinjas) | `gun_reload_-_starninjas/gun_reload.1.ogg` | cut 0.16-0.95s |
| `equip_heavy.ogg` | Pulling and Releasing Barrett M82A1 Charging Handle to Load Round 2 (Freesound #855599) (qubodup) | `fs_855599.mp3` | cut 0.40-0.86s |
| `equip_shotgun.ogg` | Gun reload sounds (SpringySpringo) | `shotguncock_0.wav` | cut 0.02-0.47s |
| `shell_brass_1.ogg` | .30 Shell Bouncing (Freesound #205126) (Danwardvs) | `fs_205126.mp3` | cut 2.86-3.40s |
| `shell_brass_2.ogg` | .30 Shell Bouncing (Freesound #205126) (Danwardvs) | `fs_205126.mp3` | cut 5.14-5.70s |
| `shell_brass_3.ogg` | Bouncing Shell Casings (Various Sizes) (Freesound #318964) (GryffDavid) | `fs_318964.mp3` | cut 2.60-3.10s |
| `shell_shotgun_1.ogg` | Shotgun shell ejection.aif (Freesound #147261) (JohnDelayniKIng) | `fs_147261.mp3` | cut 1.05-1.65s |
| `shell_shotgun_2.ogg` | Shotgun shell ejection.aif (Freesound #147261) (JohnDelayniKIng) | `fs_147261.mp3` | cut 2.68-3.28s |
| `imp_metal_1.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_metal_hit_01.ogg` | cut 0.00-0.24s |
| `imp_metal_2.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_metal_hit_04.ogg` | cut 0.00-0.40s |
| `imp_metal_3.ogg` | Impact (qubodup) | `qubodupImpact/qubodupImpact/qubodupImpactMetal.flac` | cut 0.00-0.50s |
| `imp_concrete_1.ogg` | Concrete Hit 2 (Freesound #321478) (dslrguide) | `fs_321478.mp3` | cut 0.44-0.84s |
| `imp_concrete_2.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_rock_hit_01.ogg` | cut 0.00-0.11s |
| `imp_concrete_3.ogg` | Impact (qubodup) | `qubodupImpact/qubodupImpact/qubodupImpactStone.flac` | cut 0.00-0.50s |
| `imp_wood_1.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_wood_hit_01.ogg` | cut 0.00-0.25s |
| `imp_wood_2.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_wood_hit_02.ogg` | cut 0.00-0.28s |
| `imp_wood_3.ogg` | Impact (qubodup) | `qubodupImpact/qubodupImpact/qubodupImpactWood.flac` | cut 0.00-0.45s |
| `imp_glass_1.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_glass_hit_01.ogg` | cut 0.00-0.30s |
| `imp_glass_2.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_glass_hit_02.ogg` | cut 0.00-0.33s |
| `imp_glass_3.ogg` | hit - glass - window 01.wav (Freesound #406261) (Anthousai) | `fs_406261.mp3` | cut 0.05-0.70s |
| `imp_dirt_1.ogg` | Foley_Rocks_Stones_Impacts_Mono.wav (Freesound #567701) (Nox_Sound) | `fs_567701.mp3` | cut 1.54-1.85s, lowpass 4000 |
| `imp_dirt_2.ogg` | Foley_Rocks_Stones_Impacts_Mono.wav (Freesound #567701) (Nox_Sound) | `fs_567701.mp3` | cut 4.09-4.40s, lowpass 4000 |
| `imp_dirt_3.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_rock_falling_04.ogg` | cut 0.00-0.32s, lowpass 3500 |
| `imp_armor_1.ogg` | Metal Impact Sounds (BMacZero) | `thud2.wav` | cut 0.00-0.58s, lowpass 5000 |
| `imp_armor_2.ogg` | Metal Impact Sounds (BMacZero) | `thud3.wav` | cut 0.00-0.42s, lowpass 5000 |
| `imp_armor_3.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_metal_hit_02.ogg` | cut 0.00-0.55s, lowpass 3800 |
| `imp_drone_1.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_metal_hit_05.ogg` | cut 0.00-0.36s + fs_94132.mp3 0.10-0.36s x0.6 |
| `imp_drone_2.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_metal_hit_06.ogg` | cut 0.00-0.37s + fs_160421.mp3 0.00-0.30s x0.35 |
| `imp_drone_3.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_metal_hit_03.ogg` | cut 0.00-0.46s + fs_160421.mp3 0.40-0.70s x0.35 |
| `imp_shield_1.ogg` | Shield Hit 2 (Freesound #138489) (JustInvoke) | `fs_138489.mp3` | cut 0.00-0.11s |
| `imp_shield_2.ogg` | Ship_Hit_Shields.wav (Freesound #350602) (Lambich) | `fs_350602.mp3` | cut 0.02-0.29s |
| `imp_shield_3.ogg` | scifi hit thing 2.wav (Freesound #478809) (IanStarGem) | `fs_478809.mp3` | cut 1.00-1.60s |
| `imp_generic_1.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_hit_04.ogg` | cut 0.00-0.40s |
| `imp_generic_2.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_hit_10.ogg` | cut 0.00-0.30s |
| `imp_generic_3.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_hit_11.ogg` | cut 0.00-0.30s |
| `imp_unknown_1.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_hit_05.ogg` | cut 0.00-0.27s, lowpass 6000 |
| `imp_unknown_2.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_hit_09.ogg` | cut 0.00-0.26s, lowpass 6000 |
| `imp_unknown_3.ogg` | 75 CC0 breaking / falling / hit sfx (rubberduck) | `sfx_breaking_and_falling/bfh1_misc_04.ogg` | cut 0.00-0.25s, lowpass 6000 |
| `fb_hit_tick.ogg` | Metal Impact Sounds (BMacZero) | `clink2.wav` | cut 0.00-0.12s, highpass 1500 |
| `fb_kill_thud.ogg` | Metal Impact Sounds (BMacZero) | `thud3.wav` | cut 0.00-0.42s + clink3.wav 0.00-0.20s x0.35, lowpass 2500 |
| `fb_blocked.ogg` | Metal Impact Sounds (BMacZero) | `bong1.wav` | cut 0.00-0.30s, lowpass 2200 |
| `fb_damage.ogg` | Metal Impact Sounds (BMacZero) | `thud2.wav` | cut 0.00-0.45s, lowpass 1400 |
