import unittest
from gen_hitbox import hitbox


class HitboxTest(unittest.TestCase):
    def test_corners(self):
        for size in [(35, 36), (17, 18), (43, 27), (49, 27), (153, 18), (256, 256)]:
            alpha = hitbox(*size).getchannel("A")
            self.assertEqual(alpha.getpixel((0, 0)), 1)
            self.assertEqual(alpha.getpixel((-1, -1)), 1)
            self.assertEqual(alpha.histogram()[1:], [2] + [0] * 254)

    def test_invalid_size(self):
        for size in [(0,18), (36,1), (257,9)]:
            with self.assertRaises(ValueError):
                hitbox(*size)
