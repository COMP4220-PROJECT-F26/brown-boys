import importlib.util
from pathlib import Path
import unittest

spec=importlib.util.spec_from_file_location('math_check',Path(__file__).resolve().parents[1]/'scripts/check_math.py')
math_check=importlib.util.module_from_spec(spec);spec.loader.exec_module(math_check)

class MathTests(unittest.TestCase):
    def test_known_assignment_error_is_not_accepted(self):
        original='(x-(-b+sqrt(b**2-4*c))/2)*(x-(-b-sqrt(b**2-4*c))/2)'
        result=math_check.check(original,'x**2+b*x+a*c')
        self.assertEqual(result['result'],'mismatch')
        self.assertEqual(math_check.check(original,'x**2+b*x+c')['result'],'match')

    def test_equivalent_reordered_polynomials(self):
        self.assertEqual(math_check.check('(x-2)*(x-3)','6+x**2-5*x')['result'],'match')

    def test_exact_rational_arithmetic(self):
        self.assertEqual(math_check.check('1/3+1/6','1/2')['result'],'match')
        self.assertEqual(math_check.check('2+2','5')['result'],'mismatch')

    def test_unknown_domain_or_functions_are_not_declared_correct(self):
        for expression in ('x/x','sin(x)','abs(x)','1/0','x**-1','sqrt(x)'):
            with self.subTest(expression=expression):
                self.assertEqual(math_check.check(expression,expression)['result'],'unsupported')

    def test_uploaded_code_and_parser_escapes_cannot_execute(self):
        for expression in ('__import__("os").system("echo unsafe")','x.__class__','[x for x in range(10)]','(lambda:1)()','open("/tmp/probe","w")','True','x[0]','sqrt(x, y)','sqrt(x=1)'):
            with self.subTest(expression=expression):
                self.assertEqual(math_check.check(expression,'1')['result'],'unsupported')

    def test_complexity_limits(self):
        for expression in ('x**100000000','((x+y)**8)**8','100000000000000000','+'.join(['x']*200)):
            self.assertEqual(math_check.check(expression,'0')['result'],'unsupported')

if __name__=='__main__':unittest.main()
