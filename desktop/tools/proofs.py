#!/usr/bin/env python3
"""The closed forms behind the colour engine (src-tauri/src/core/color.rs), checked symbolically.

Every check asserts; the script prints one line per section and exits non-zero on the first that
fails. tools/verify.sh runs it. Needs sympy (python3 -m pip install sympy, or the python3-sympy package).
usage: python3 tools/proofs.py
"""
import sympy as sp

R = sp.Rational


def section(name):
    print(f"ok  {name}")


Y = sp.symbols("Y", nonnegative=True)
x_of = lambda y: (2 * sp.log(y + R(5, 100)) - sp.log(R(5, 100) * R(105, 100))) / sp.log(21)
assert sp.simplify(x_of(0)) == -1 and sp.simplify(x_of(1)) == 1
y1, y2 = sp.symbols("y1 y2", nonnegative=True)
ratio = (y1 + R(5, 100)) / (y2 + R(5, 100))
assert sp.simplify(21 ** ((x_of(y1) - x_of(y2)) / 2) - ratio) == 0
r = sp.symbols("r", positive=True)
span = 2 * sp.log(r) / sp.log(21)
assert sp.simplify(21 ** (span / 2) - r) == 0
y0 = sp.solve(sp.Eq(x_of(Y), 0), Y)[0]
assert sp.simplify((1 + R(5, 100)) / (y0 + R(5, 100)) - sp.sqrt(21)) == 0 and sp.sqrt(21) > R(9, 2)
section("contrast path: x(0) = -1, x(1) = 1, contrast = 21^(|dx|/2), span(r) = 2 ln r / ln 21, origin ties at sqrt(21) > 4.5")

AA = R(9, 2)
assert AA**2 <= 21 and sp.N(2 * span.subs(r, AA)) <= 2
section("AA^2 = 20.25 <= 21: one ground always leaves a side where AA can be reached")

assert R(1, 2**24) < R(1, 255) / R(1292, 100)
section("24 bisection steps resolve 2^-24 < 1/(255*12.92), the smallest byte step in linear light")

print("all proofs hold")
