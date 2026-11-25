#!/usr/bin/env python3
"""Restricted polynomial equivalence checks. Never eval/sympify model-provided text."""
import ast
import json
import sys

def check(expected, actual):
    import sympy as sp
    symbols = {}
    def parse(text):
        if not isinstance(text, str) or not 0 < len(text) <= 600:
            raise ValueError("expression length")
        tree = ast.parse(text, mode="eval")
        if sum(1 for _ in ast.walk(tree)) > 120:
            raise ValueError("expression complexity")
        def degree_bound(n):
            if isinstance(n, ast.Expression): return degree_bound(n.body)
            if isinstance(n, ast.Constant): return 0
            if isinstance(n, ast.Name): return 1
            if isinstance(n, ast.UnaryOp): return degree_bound(n.operand)
            if isinstance(n, ast.Call): return sum(degree_bound(x) for x in n.args)
            if isinstance(n, ast.BinOp):
                a, b = degree_bound(n.left), degree_bound(n.right)
                if isinstance(n.op, ast.Pow):
                    if not isinstance(n.right, ast.Constant) or type(n.right.value) is not int or not 0 <= n.right.value <= 8:
                        raise ValueError("power complexity")
                    value = a * n.right.value
                elif isinstance(n.op, (ast.Add, ast.Sub)): value = max(a, b)
                else: value = a + b
                if value > 12: raise ValueError("degree complexity")
                return value
            raise ValueError("unsupported syntax")
        degree_bound(tree)
        def visit(n):
            if isinstance(n, ast.Expression): return visit(n.body)
            if isinstance(n, ast.Constant) and type(n.value) in (int, float):
                if abs(n.value) > 1000000: raise ValueError("number too large")
                return sp.Rational(str(n.value))
            if isinstance(n, ast.Name) and len(n.id) == 1 and n.id.isascii() and n.id.islower():
                if n.id not in symbols:
                    if len(symbols) >= 8: raise ValueError("too many variables")
                    symbols[n.id] = sp.Symbol(n.id)
                return symbols[n.id]
            if isinstance(n, ast.UnaryOp) and isinstance(n.op, (ast.UAdd, ast.USub)):
                value = visit(n.operand)
                return value if isinstance(n.op, ast.UAdd) else -value
            if isinstance(n, ast.BinOp):
                left, right = visit(n.left), visit(n.right)
                if isinstance(n.op, ast.Add): return left + right
                if isinstance(n.op, ast.Sub): return left - right
                if isinstance(n.op, ast.Mult): return left * right
                if isinstance(n.op, ast.Div) and right.is_number and right != 0: return left / right
                if isinstance(n.op, ast.Pow) and right.is_Integer and 0 <= right <= 8: return left ** int(right)
            if isinstance(n, ast.Call) and isinstance(n.func, ast.Name) and n.func.id == "sqrt" and len(n.args) == 1 and not n.keywords:
                return sp.sqrt(visit(n.args[0]))
            raise ValueError("unsupported expression")
        return visit(tree)
    try:
        reference, student = parse(expected), parse(actual)
        reference, student = sp.expand(reference), sp.expand(student)
        variables = sorted(reference.free_symbols | student.free_symbols, key=str)
        if variables and (not reference.is_polynomial(*variables) or not student.is_polynomial(*variables)):
            raise ValueError("not polynomial after expansion")
        difference = sp.expand(reference - student)
        if difference == 0:
            result = "match"
        elif variables:
            coefficients = sp.Poly(difference, *variables).coeffs()
            if any(c.is_zero is False for c in coefficients): result = "mismatch"
            else: raise ValueError("undecidable coefficient")
        elif difference.is_zero is False:
            result = "mismatch"
        else:
            raise ValueError("undecidable")
        return {"result": result, "expected": str(reference)[:1000], "actual": str(student)[:1000],
                "scope": "Polynomial equivalence on the shared defined domain; transcription and reasoning are not verified."}
    except (ValueError, SyntaxError, TypeError, ZeroDivisionError, OverflowError):
        return {"result": "unsupported", "expected": "", "actual": "", "scope": "This expression needs manual review."}

def main():
    request = json.loads(sys.stdin.read(5000))
    print(json.dumps(check(request.get("expected"), request.get("actual"))))

if __name__ == "__main__":
    try: main()
    except ImportError:
        print(json.dumps({"result":"unavailable", "expected":"", "actual":"", "scope":"Math checking is not installed on this computer."}))
    except Exception:
        print(json.dumps({"result":"unsupported", "expected":"", "actual":"", "scope":"This expression needs manual review."}))
