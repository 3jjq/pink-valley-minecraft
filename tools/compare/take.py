"""Takes the reference pictures of the original with the player's own GZDoom.

usage: python -I take.py <folder of the original> <folder with <map>.txt camera lists>
The pictures land next to the lists. They show the original's art, so they stay out of Git.
"""
import os, subprocess, sys, zipfile

game, out = (os.path.abspath(p) for p in sys.argv[1:3])
here = os.path.dirname(os.path.abspath(__file__))
helper = os.path.join(out, "helper.pk3")
with zipfile.ZipFile(helper, "w") as z:
    for n in ("zscript.zs", "zmapinfo.txt"):
        z.write(os.path.join(here, n), n)
# An own, empty config: the player's settings and saves are never touched.
settings = {"gl_texture_filter": 0, "gl_texture_filter_anisotropic": 1, "gl_lightmode": 1, "gl_fogmode": 2, "gl_spriteclip": 1, "r_fakecontrast": 1, "screenblocks": 12, "r_drawplayersprites": 0,
            "use_mouse": 0, "snd_mastervolume": 0, "vid_fps": 0, "vid_vsync": 0, "disableautosave": 1, "con_notifytime": 0, "show_messages": 0, "crosshair": 0, "am_cheat": 0, "wipetype": 0, "gl_multisample": 1,
            "i_pauseinbackground": 0, "vid_activeinbackground": 1, "gl_ssao": 0, "gl_bloom": 0, "gl_fxaa": 0, "vid_gamma": 1, "vid_contrast": 1, "vid_brightness": 0, "gl_mirror_envmap": 1, "vid_scalemode": 5, "vid_scale_customwidth": 854, "vid_scale_customheight": 480, "vid_scale_custompixelaspect": 1, "r_mirror_recursions": 4}
running = []
for f in sorted(os.listdir(out)):
    if not f.endswith(".txt"):
        continue
    name = f[:-4]
    points = open(os.path.join(out, f)).read().split()
    cmd = "; ".join(f"{k} {v}" for k, v in settings.items()) + "; wait 90; "
    for i, p in enumerate(points):
        # A full path, because GZDoom would add its own folder.
        shot = os.path.join(out, f"{name}-{i:02}-gzdoom.png").replace("\\", "/")
        # Weapons take their time to come up.
        what = f"netevent {p}; r_drawplayersprites 1; wait 120" if p.startswith("eye:") else f"netevent pvcam:{p}; wait 4"
        cmd += f'{what}; screenshot "{shot}"; wait 2; '
    cfg = os.path.join(out, name + ".cfg")
    open(cfg, "w").write(cmd + "quit\n")
    running.append((name, subprocess.Popen([os.path.join(game, "gzdoom.exe"), "-config", os.path.join(out, name + ".ini"), "-savedir", out, "-iwad", os.path.join(game, "freedoom2.wad"), "-file", os.path.join(game, "THE_PINK_VALLEY_ENG.pk3"), helper,
        "+vid_fullscreen", "0", "-nosound", "-skill", "1", "+map", name, "-noautoload", "+logfile", os.path.join(out, name + ".log"), "+exec", cfg], cwd=out)))
    if len(running) == 4 or f == sorted(x for x in os.listdir(out) if x.endswith(".txt"))[-1]:
        for n, p in running:
            try:
                p.wait(90)
            except subprocess.TimeoutExpired:
                p.kill()
                print(n, "took too long and was closed")
        running = []
