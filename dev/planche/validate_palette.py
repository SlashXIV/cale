"""Validation mathématique des palettes de Cale (WCAG 2.2 + Machado 2009 OKLab).

Reproduit exactement les seuils de PaletteContrastTest.kt (atelier/DESIGN.md) :
- Texte courant : >= 7,0:1 (AAA) sur les deux surfaces principales
- Texte secondaire, accents, statuts et couleurs sémantiques : >= 4,5:1 (AA)
- Éléments graphiques / bordures actives : >= 3,0:1
- Daltonisme (Machado 2009, sévérité 1,0, protan & deutan) : ΔE OKLab * 100 >= 8,0
"""

import math
import sys

# Matrices Machado 2009 (sévérité 1.0), en RGB linéaire
PROTAN = [
    [0.152286, 1.052583, -0.204868],
    [0.114503, 0.786281,  0.099216],
    [-0.003882, -0.048116, 1.051998],
]

DEUTAN = [
    [0.367322, 0.860646, -0.227968],
    [0.280085, 0.672501,  0.047413],
    [-0.011820, 0.042940, 0.968881],
]


def hex_to_rgb(h: str) -> tuple[float, float, float]:
    h = h.lstrip("#")
    return tuple(int(h[i : i + 2], 16) / 255.0 for i in (0, 2, 4))


def srgb_to_lin(v: float) -> float:
    return v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4


def lin_to_srgb(v: float) -> float:
    v = max(0.0, min(1.0, v))
    return 12.92 * v if v <= 0.0031308 else 1.055 * (v ** (1.0 / 2.4)) - 0.055


def rgb_to_hex(rgb: tuple[float, float, float]) -> str:
    return "#" + "".join(f"{round(max(0.0, min(1.0, c)) * 255):02X}" for c in rgb)


def luminance(h: str) -> float:
    r, g, b = (srgb_to_lin(c) for c in hex_to_rgb(h))
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(a: str, b: str) -> float:
    la, lb = luminance(a), luminance(b)
    hi, lo = max(la, lb), min(la, lb)
    return (hi + 0.05) / (lo + 0.05)


def simulate_lin(h: str, m: list[list[float]]) -> list[float]:
    rgb = [srgb_to_lin(c) for c in hex_to_rgb(h)]
    return [
        max(0.0, min(1.0, m[i][0] * rgb[0] + m[i][1] * rgb[1] + m[i][2] * rgb[2]))
        for i in range(3)
    ]


def simulate_hex(h: str, m: list[list[float]]) -> str:
    lin = simulate_lin(h, m)
    return rgb_to_hex(tuple(lin_to_srgb(c) for c in lin))


def oklab(rgb_lin: list[float]) -> tuple[float, float, float]:
    r, g, b = rgb_lin
    l_ = math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    m_ = math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    s_ = math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    L = 0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_
    a = 1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_
    b_ = 0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_
    return (L, a, b_)


def delta_e(a_lin: list[float], b_lin: list[float]) -> float:
    la, aa, ba = oklab(a_lin)
    lb, ab, bb = oklab(b_lin)
    return 100.0 * math.sqrt((la - lb) ** 2 + (aa - ab) ** 2 + (ba - bb) ** 2)


PALETTES = {
    "Cale nuit (sombre)": {
        "bg": "#0D120F",
        "surface": "#151C17",
        "surface2": "#1E2821",
        "recess": "#090D0A",
        "edge": "#546A5C",         # Bordures de contrôles (>= 3:1 sur bg)
        "edge_subtle": "#26332A",  # Filets séparateurs discrets
        "ink": "#EDF2E8",
        "ink2": "#A7B7AA",
        "dim": "#859789",
        "accent": "#A6DC50",       # Lichen vif (très lumineux)
        "on_accent": "#0D120F",
        "secondary": "#5AC2EE",    # Acier bleu
        "danger": "#FF7575",
        # 5 familles sémantiques étagées sur (Luminosité L, axe Bleu-Jaune b*)
        "sem_folder": "#B8E860",   # Lichen clair (L très haut, jaune-vert)
        "sem_media": "#4FB8E8",    # Acier bleu soutenu (L moyen-haut, bleu)
        "sem_archive": "#D98A3C",  # Ambre-cuivre (L moyen, jaune-chaud)
        "sem_doc": "#DCE3DA",      # Craie minérale (L très haut, neutre achromatique)
        "sem_apk": "#EE6EA2",      # Rose-signal froid (séparé de l'ocre en protan/deutan)
    },
    "Pierre de quai (clair)": {
        "bg": "#ECEFE8",
        "surface": "#F7F9F5",
        "surface2": "#FFFFFF",
        "recess": "#DDE4D8",
        "edge": "#6D7C6B",         # Bordures de contrôles (>= 3:1 sur bg & surface)
        "edge_subtle": "#CBD4C7",  # Filets séparateurs discrets
        "ink": "#141A13",
        "ink2": "#3C493B",
        "dim": "#4F5E4E",
        "accent": "#2B5B13",       # Forêt-olive
        "on_accent": "#F7F9F5",
        "secondary": "#10587A",    # Ardoise marine
        "danger": "#B22222",
        # 5 familles sémantiques étagées sur (L, b*) pour passer >= 4.5:1 ET ΔE >= 8 en protan/deutan
        "sem_folder": "#1C4509",   # Forêt profond (très sombre, vert-jaune)
        "sem_media": "#0B5EA8",    # Bleu marine soutenu (moyen, bleu fort)
        "sem_archive": "#945B00",  # Ocre doré (>= 4.5:1 sur bg & surface)
        "sem_doc": "#636C64",      # Pierre neutre (moyen-clair, achromatique)
        "sem_apk": "#5B1454",      # Prune profond (très sombre, froid bleuté)
    },
}


def main() -> int:
    failures = []
    for pname, p in PALETTES.items():
        print(f"\n=== {pname} ===")
        checks = [
            ("ink / bg", p["ink"], p["bg"], 7.0),
            ("ink / surface", p["ink"], p["surface"], 7.0),
            ("ink / surface2", p["ink"], p["surface2"], 7.0),
            ("on_accent / accent", p["on_accent"], p["accent"], 7.0),
            ("ink2 / bg", p["ink2"], p["bg"], 4.5),
            ("ink2 / surface", p["ink2"], p["surface"], 4.5),
            ("dim / bg", p["dim"], p["bg"], 4.5),
            ("dim / surface", p["dim"], p["surface"], 4.5),
            ("accent / bg", p["accent"], p["bg"], 4.5),
            ("accent / surface", p["accent"], p["surface"], 4.5),
            ("secondary / surface", p["secondary"], p["surface"], 4.5),
            ("danger / surface", p["danger"], p["surface"], 4.5),
            ("edge / bg (graphique)", p["edge"], p["bg"], 3.0),
            ("sem_folder / surface", p["sem_folder"], p["surface"], 4.5),
            ("sem_media / surface", p["sem_media"], p["surface"], 4.5),
            ("sem_archive / surface", p["sem_archive"], p["surface"], 4.5),
            ("sem_doc / surface", p["sem_doc"], p["surface"], 4.5),
            ("sem_apk / surface", p["sem_apk"], p["surface"], 4.5),
        ]
        for label, fg, bg, minimum in checks:
            r = contrast(fg, bg)
            status = "OK" if r >= minimum else "FAIL"
            print(f"  [{status:4}] {label:24} {fg} / {bg} = {r:5.2f}:1 (min {minimum:.1f})")
            if r < minimum:
                failures.append(f"{pname} :: {label} = {r:.2f}:1 < {minimum}")

        # Paires sémantiques principales en daltonisme (protan + deutan)
        sem_keys = ["sem_folder", "sem_media", "sem_archive", "sem_doc", "sem_apk"]
        print("  -- Daltonisme (Machado 2009 OKLab ΔE*100 >= 8) --")
        for i in range(len(sem_keys)):
            for j in range(i + 1, len(sem_keys)):
                k1, k2 = sem_keys[i], sem_keys[j]
                c1, c2 = p[k1], p[k2]
                dp = delta_e(simulate_lin(c1, PROTAN), simulate_lin(c2, PROTAN))
                dd = delta_e(simulate_lin(c1, DEUTAN), simulate_lin(c2, DEUTAN))
                st = "OK" if (dp >= 8.0 and dd >= 8.0) else "WARN"
                print(f"  [{st:4}] {k1:11} vs {k2:11} | protan={dp:5.1f} | deutan={dd:5.1f}")
                if dp < 8.0 or dd < 8.0:
                    failures.append(f"{pname} :: CVD {k1}/{k2} protan={dp:.1f} deutan={dd:.1f}")

        print("  -- Aperçu hex simulés --")
        for k in sem_keys:
            print(f"    {k:11}: orig={p[k]}  protan={simulate_hex(p[k], PROTAN)}  deutan={simulate_hex(p[k], DEUTAN)}")

    if failures:
        print("\nECHECS:")
        for f in failures:
            print("  -", f)
        return 1
    print("\nTOUS LES CONTROLES PASSENT.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
