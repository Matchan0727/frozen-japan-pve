# ボーン構造

`tools/gen_docs.py` がモデル定義から生成。数値はユニット(16=1ブロック)。

## winter_bear (冬熊) — 62ボーン

```
root  pivot=[0.0, 0.0, 0.0]
  pelvis  pivot=[0.0, 17.0, 11.0]  cubes=10
    tail  pivot=[0.0, 20.5, 19.5]  cubes=1
    spine  pivot=[0.0, 19.0, 8.0]  cubes=10
      chest  pivot=[0.0, 20.0, 1.0]  cubes=60
        moon_four  pivot=[0.0, 14.0, -15.6]  cubes=1
        moon_upright  pivot=[0.0, 11.25, -2.0]  cubes=1
        upper_arm_right  pivot=[8.5, 19.0, -6.0]  cubes=2
          forearm_right  pivot=[9.0, 10.75, -6.0]  cubes=2
            paw_right  pivot=[8.75, 3.0, -7.5]  cubes=5
        upper_arm_left  pivot=[-8.5, 19.0, -6.0]  cubes=2
          forearm_left  pivot=[-9.0, 10.75, -6.0]  cubes=2
            paw_left  pivot=[-8.75, 3.0, -7.5]  cubes=5
        neck  pivot=[0.0, 22.0, -8.0]  cubes=2
          head  pivot=[0.0, 23.0, -13.0]  cubes=8
            ear_right  pivot=[5.0, 29.0, -15.5]  cubes=2
            cheek_right  pivot=[4.0, 20.5, -19.0]  cubes=1
            ear_left  pivot=[-5.0, 29.0, -15.5]  cubes=3
            cheek_left  pivot=[-4.0, 20.5, -19.0]  cubes=1
            nose  pivot=[0.0, 24.0, -25.5]  cubes=1
            mouth_inner  pivot=[0.0, 21.0, -20.0]  cubes=1
            mouth_back  pivot=[0.0, 20.0, -15.0]  cubes=1
            upper_teeth  pivot=[0.0, 21.0, -24.5]  cubes=3
            jaw  pivot=[0.0, 20.75, -15.5]  cubes=1
              lower_teeth  pivot=[0.0, 20.75, -23.5]  cubes=2
              tongue  pivot=[0.0, 20.8, -16.0]  cubes=4
            eye_right  pivot=[3.75, 26.5, -20.6]  cubes=1
            eye_left  pivot=[-3.75, 26.5, -20.6]  cubes=1
            eyelids  pivot=[0.0, 28.5, -21.2]  cubes=2
            eyebrow_right  pivot=[3.75, 29.5, -21.0]  cubes=1
            eyebrow_left  pivot=[-3.75, 29.5, -21.0]  cubes=1
            eyes_happy  pivot=[0.0, 26.5, -20.2]  cubes=2
            eyes_shock  pivot=[0.0, 26.5, -20.2]  cubes=2
            eyes_dizzy  pivot=[0.0, 26.5, -20.2]  cubes=2
            mochi_on_nose  pivot=[0.0, 24.0, -17.0]  cubes=6
            mochi_in_mouth  pivot=[0.0, 23.0, -20.0]  cubes=9
            mochi_stretch  pivot=[0.0, 23.0, -21.0]  cubes=3
            yakimochi  pivot=[0.0, 20.6, -21.5]  cubes=3
            mouth_center  pivot=[0.0, 19.5, -24.5]
            mouth_forward  pivot=[0.0, 19.5, -34.0]
            steam  pivot=[0.0, 31.0, -16.0]  cubes=6
            zunda_face  pivot=[0.0, 25.5, -15.0]  cubes=12
        zunda_back  pivot=[0.0, 16.0, -2.0]  cubes=12
    thigh_right  pivot=[7.0, 17.0, 12.0]  cubes=3
      shin_right  pivot=[7.5, 10.0, 12.0]  cubes=1
        foot_right  pivot=[7.5, 3.0, 12.0]  cubes=5
    thigh_left  pivot=[-7.0, 17.0, 12.0]  cubes=3
      shin_left  pivot=[-7.5, 10.0, 12.0]  cubes=1
        foot_left  pivot=[-7.5, 3.0, 12.0]  cubes=5
  effects  pivot=[0.0, 0.0, 0.0]
    zunda_paw_right  pivot=[1.75, 18.0, 2.0]  cubes=3
    mochi_paw_right  pivot=[1.75, 18.0, 2.0]  cubes=8
    mochi_strand_paw_right  pivot=[1.75, 19.0, 2.0]  cubes=5
    zunda_paw_left  pivot=[-1.75, 18.0, 2.0]  cubes=3
    mochi_paw_left  pivot=[-1.75, 18.0, 2.0]  cubes=7
    mochi_strand_paw_left  pivot=[-1.75, 19.0, 2.0]  cubes=5
    zunda_foot_right  pivot=[1.5, 18.0, 2.0]  cubes=3
    mochi_foot_right  pivot=[1.5, 18.0, 2.0]  cubes=7
    mochi_strand_foot_right  pivot=[1.5, 19.0, 2.0]  cubes=5
    zunda_foot_left  pivot=[-1.5, 18.0, 2.0]  cubes=3
    mochi_foot_left  pivot=[-1.5, 18.0, 2.0]  cubes=8
    mochi_strand_foot_left  pivot=[-1.5, 19.0, 2.0]  cubes=5
```

## winter_bandit (野盗) — 70ボーン

```
root  pivot=[0.0, 0.0, 0.0]
  thigh_right  pivot=[3.0, 11.5, 0.0]  cubes=2
    shin_right  pivot=[3.0, 6.5, 0.0]  cubes=1
      foot_right  pivot=[3.0, 2.5, 0.0]  cubes=3
  thigh_left  pivot=[-3.0, 11.5, 0.0]  cubes=2
    shin_left  pivot=[-3.0, 6.5, 0.0]  cubes=1
      foot_left  pivot=[-3.0, 2.5, 0.0]  cubes=3
  body  pivot=[0.0, 11.5, 0.0]  cubes=1
    waist  pivot=[0.0, 13.0, 0.0]  cubes=2
      sash_tail  pivot=[2.6, 12.0, -4.0]  cubes=2
      hem_front_right  pivot=[3.0, 13.0, -3.25]  cubes=2
      hem_front_left  pivot=[-3.0, 13.0, -3.25]  cubes=2
      hem_back  pivot=[0.0, 13.0, 3.25]  cubes=1
    chest  pivot=[0.0, 14.0, 0.0]  cubes=9
      upper_arm_right  pivot=[6.5, 20.0, 0.0]  cubes=2
        forearm_right  pivot=[7.25, 15.0, 0.0]  cubes=2
          hand_right  pivot=[7.25, 10.75, 0.0]  cubes=2
            item_right  pivot=[7.25, 9.25, -0.25]
              weapon  pivot=[7.25, 9.25, -0.25]  cubes=5
        mino_right  pivot=[6.5, 21.0, 0.0]  cubes=4
      upper_arm_left  pivot=[-6.5, 20.0, 0.0]  cubes=2
        forearm_left  pivot=[-7.25, 15.0, 0.0]  cubes=2
          hand_left  pivot=[-7.25, 10.75, 0.0]  cubes=2
            item_left  pivot=[-7.25, 9.25, -0.25]
        mino_left  pivot=[-6.5, 21.0, 0.0]  cubes=4
      neck  pivot=[0.0, 21.0, 0.0]  cubes=1
        head  pivot=[0.0, 23.5, -0.75]  cubes=9
          mouth_back  pivot=[0.0, 24.88, 0.17]  cubes=1
          mouth_inner  pivot=[0.0, 26.26, -0.75]  cubes=1
          upper_teeth  pivot=[0.0, 26.26, -4.71]  cubes=5
          cheek_right  pivot=[4.14, 25.11, -2.13]  cubes=1
          cheek_left  pivot=[-4.14, 25.11, -2.13]  cubes=1
          jaw  pivot=[0.0, 26.26, 0.17]  cubes=8
            lower_teeth  pivot=[0.0, 25.57, -4.43]  cubes=3
            tongue  pivot=[0.0, 25.62, -0.29]  cubes=1
          eye_right  pivot=[2.3, 29.02, -5.35]  cubes=1
          eye_left  pivot=[-2.3, 29.02, -5.35]  cubes=1
          eyelids  pivot=[0.0, 30.49, -5.63]  cubes=2
          eyebrow_right  pivot=[2.3, 30.86, -5.72]  cubes=1
          eyebrow_left  pivot=[-2.3, 30.86, -5.72]  cubes=1
          nose  pivot=[0.0, 28.1, -5.35]  cubes=2
          eyes_happy  pivot=[0.0, 29.02, -4.98]  cubes=2
          eyes_shock  pivot=[0.0, 29.02, -4.98]  cubes=2
          eyes_dizzy  pivot=[0.0, 29.02, -4.98]  cubes=2
          face_red  pivot=[0.0, 28.1, -4.94]  cubes=3
          tears  pivot=[0.0, 28.1, -4.98]  cubes=4
          sweat  pivot=[3.68, 30.86, -4.43]  cubes=2
          mochi_in_mouth  pivot=[0.0, 27.65, -3.51]  cubes=9
          mochi_stretch  pivot=[0.0, 28.06, -3.51]  cubes=1
          mochi_tip  pivot=[0.0, 28.06, -3.51]  cubes=3
          mouth_center  pivot=[0.0, 24.19, -5.35]
          mouth_forward  pivot=[0.0, 24.19, -12.71]
          headband  pivot=[0.0, 31.78, -0.75]  cubes=12
            headband_tail  pivot=[-4.6, 26.26, 5.0]  cubes=3
          steam  pivot=[0.0, 29.94, -0.75]  cubes=9
          stun_stars  pivot=[0.0, 29.48, -0.75]  cubes=6
          jaw_hinge  pivot=[0.0, 26.26, 0.17]  cubes=2
      cape  pivot=[0.0, 21.0, 3.0]  cubes=8
      bundle  pivot=[0.0, 16.0, 3.5]  cubes=9
      bundle_tie  pivot=[0.0, 18.0, -3.6]  cubes=7
      loot  pivot=[0.0, 17.0, 0.0]  cubes=5
      zunda_body  pivot=[0.0, 17.0, 0.0]  cubes=9
      mochi_body  pivot=[0.0, 17.0, 0.0]  cubes=6
  effects  pivot=[0.0, 0.0, 0.0]
    mochi_feet_right  pivot=[3.0, 15.0, -0.5]  cubes=3
    mochi_strand_right  pivot=[3.0, 15.2, -0.5]  cubes=1
    zunda_feet_right  pivot=[3.0, 15.0, -0.5]  cubes=3
    mochi_feet_left  pivot=[-3.0, 15.0, -0.5]  cubes=3
    mochi_strand_left  pivot=[-3.0, 15.2, -0.5]  cubes=1
    zunda_feet_left  pivot=[-3.0, 15.0, -0.5]  cubes=3
```

## winter_bandit_firewood (薪泥棒) — 69ボーン

```
root  pivot=[0.0, 0.0, 0.0]
  thigh_right  pivot=[3.0, 11.5, 0.0]  cubes=2
    shin_right  pivot=[3.0, 6.5, 0.0]  cubes=1
      foot_right  pivot=[3.0, 2.5, 0.0]  cubes=3
  thigh_left  pivot=[-3.0, 11.5, 0.0]  cubes=2
    shin_left  pivot=[-3.0, 6.5, 0.0]  cubes=1
      foot_left  pivot=[-3.0, 2.5, 0.0]  cubes=3
  body  pivot=[0.0, 11.5, 0.0]  cubes=1
    waist  pivot=[0.0, 13.0, 0.0]  cubes=2
      sash_tail  pivot=[2.6, 12.0, -4.0]  cubes=2
      hem_front_right  pivot=[3.0, 13.0, -3.25]  cubes=2
      hem_front_left  pivot=[-3.0, 13.0, -3.25]  cubes=2
      hem_back  pivot=[0.0, 13.0, 3.25]  cubes=1
    chest  pivot=[0.0, 14.0, 0.0]  cubes=13
      upper_arm_right  pivot=[6.5, 20.0, 0.0]  cubes=2
        forearm_right  pivot=[7.25, 15.0, 0.0]  cubes=2
          hand_right  pivot=[7.25, 10.75, 0.0]  cubes=2
            item_right  pivot=[7.25, 9.25, -0.25]
              weapon  pivot=[7.25, 9.25, -0.25]  cubes=4
      upper_arm_left  pivot=[-6.5, 20.0, 0.0]  cubes=2
        forearm_left  pivot=[-7.25, 15.0, 0.0]  cubes=2
          hand_left  pivot=[-7.25, 10.75, 0.0]  cubes=2
            item_left  pivot=[-7.25, 9.25, -0.25]
      neck  pivot=[0.0, 21.0, 0.0]  cubes=1
        head  pivot=[0.0, 23.5, -0.75]  cubes=9
          mouth_back  pivot=[0.0, 24.88, 0.17]  cubes=1
          mouth_inner  pivot=[0.0, 26.26, -0.75]  cubes=1
          upper_teeth  pivot=[0.0, 26.26, -4.71]  cubes=5
          cheek_right  pivot=[4.14, 25.11, -2.13]  cubes=1
          cheek_left  pivot=[-4.14, 25.11, -2.13]  cubes=1
          jaw  pivot=[0.0, 26.26, 0.17]  cubes=8
            lower_teeth  pivot=[0.0, 25.57, -4.43]  cubes=3
            tongue  pivot=[0.0, 25.62, -0.29]  cubes=1
          eye_right  pivot=[2.3, 29.02, -5.35]  cubes=1
          eye_left  pivot=[-2.3, 29.02, -5.35]  cubes=1
          eyelids  pivot=[0.0, 30.49, -5.63]  cubes=2
          eyebrow_right  pivot=[2.3, 30.86, -5.72]  cubes=1
          eyebrow_left  pivot=[-2.3, 30.86, -5.72]  cubes=1
          nose  pivot=[0.0, 28.1, -5.35]  cubes=2
          eyes_happy  pivot=[0.0, 29.02, -4.98]  cubes=2
          eyes_shock  pivot=[0.0, 29.02, -4.98]  cubes=2
          eyes_dizzy  pivot=[0.0, 29.02, -4.98]  cubes=2
          face_red  pivot=[0.0, 28.1, -4.94]  cubes=3
          tears  pivot=[0.0, 28.1, -4.98]  cubes=4
          sweat  pivot=[3.68, 30.86, -4.43]  cubes=2
          mochi_in_mouth  pivot=[0.0, 27.65, -3.51]  cubes=9
          mochi_stretch  pivot=[0.0, 28.06, -3.51]  cubes=1
          mochi_tip  pivot=[0.0, 28.06, -3.51]  cubes=3
          mouth_center  pivot=[0.0, 24.19, -5.35]
          mouth_forward  pivot=[0.0, 24.19, -12.71]
          headband  pivot=[0.0, 31.78, -0.75]  cubes=20
          steam  pivot=[0.0, 29.94, -0.75]  cubes=9
          stun_stars  pivot=[0.0, 29.48, -0.75]  cubes=6
          jaw_hinge  pivot=[0.0, 26.26, 0.17]  cubes=2
      shoiko  pivot=[0.0, 18.0, 2.6]  cubes=6
        shoiko_shelf  pivot=[0.0, 10.6, 4.6]  cubes=2
        firewood_low  pivot=[0.0, 11.25, 9.6]  cubes=16
        firewood_mid  pivot=[0.0, 20.5, 9.6]  cubes=12
        firewood_top  pivot=[0.0, 29.75, 9.1]  cubes=7
      loot  pivot=[0.0, 17.0, 0.0]  cubes=5
      zunda_body  pivot=[0.0, 17.0, 0.0]  cubes=9
      mochi_body  pivot=[0.0, 17.0, 0.0]  cubes=6
  effects  pivot=[0.0, 0.0, 0.0]
    mochi_feet_right  pivot=[3.0, 15.0, -0.5]  cubes=3
    mochi_strand_right  pivot=[3.0, 15.2, -0.5]  cubes=1
    zunda_feet_right  pivot=[3.0, 15.0, -0.5]  cubes=3
    mochi_feet_left  pivot=[-3.0, 15.0, -0.5]  cubes=3
    mochi_strand_left  pivot=[-3.0, 15.2, -0.5]  cubes=1
    zunda_feet_left  pivot=[-3.0, 15.0, -0.5]  cubes=3
```

## winter_bandit_food (食料泥棒) — 69ボーン

```
root  pivot=[0.0, 0.0, 0.0]
  thigh_right  pivot=[3.0, 11.5, 0.0]  cubes=2
    shin_right  pivot=[3.0, 6.5, 0.0]  cubes=1
      foot_right  pivot=[3.0, 2.5, 0.0]  cubes=3
  thigh_left  pivot=[-3.0, 11.5, 0.0]  cubes=2
    shin_left  pivot=[-3.0, 6.5, 0.0]  cubes=1
      foot_left  pivot=[-3.0, 2.5, 0.0]  cubes=3
  body  pivot=[0.0, 11.5, 0.0]  cubes=1
    waist  pivot=[0.0, 13.0, 0.0]  cubes=2
      sash_tail  pivot=[2.6, 12.0, -4.0]  cubes=2
      hem_front_right  pivot=[3.0, 13.0, -3.25]  cubes=2
      hem_front_left  pivot=[-3.0, 13.0, -3.25]  cubes=2
      hem_back  pivot=[0.0, 13.0, 3.25]  cubes=1
    chest  pivot=[0.0, 14.0, 0.0]  cubes=17
      upper_arm_right  pivot=[6.5, 20.0, 0.0]  cubes=2
        forearm_right  pivot=[7.25, 15.0, 0.0]  cubes=2
          hand_right  pivot=[7.25, 10.75, 0.0]  cubes=2
            item_right  pivot=[7.25, 9.25, -0.25]
              weapon  pivot=[7.25, 9.25, -0.25]  cubes=4
      upper_arm_left  pivot=[-6.5, 20.0, 0.0]  cubes=2
        forearm_left  pivot=[-7.25, 15.0, 0.0]  cubes=2
          hand_left  pivot=[-7.25, 10.75, 0.0]  cubes=2
            item_left  pivot=[-7.25, 9.25, -0.25]
      neck  pivot=[0.0, 21.0, 0.0]  cubes=1
        head  pivot=[0.0, 23.5, -0.75]  cubes=11
          mouth_back  pivot=[0.0, 24.88, 0.17]  cubes=1
          mouth_inner  pivot=[0.0, 26.26, -0.75]  cubes=1
          upper_teeth  pivot=[0.0, 26.26, -4.71]  cubes=5
          cheek_right  pivot=[4.14, 25.11, -2.13]  cubes=1
          cheek_left  pivot=[-4.14, 25.11, -2.13]  cubes=1
          jaw  pivot=[0.0, 26.26, 0.17]  cubes=8
            lower_teeth  pivot=[0.0, 25.57, -4.43]  cubes=3
            tongue  pivot=[0.0, 25.62, -0.29]  cubes=1
          eye_right  pivot=[2.3, 29.02, -5.35]  cubes=1
          eye_left  pivot=[-2.3, 29.02, -5.35]  cubes=1
          eyelids  pivot=[0.0, 30.49, -5.63]  cubes=2
          eyebrow_right  pivot=[2.3, 30.86, -5.72]  cubes=1
          eyebrow_left  pivot=[-2.3, 30.86, -5.72]  cubes=1
          nose  pivot=[0.0, 28.1, -5.35]  cubes=2
          eyes_happy  pivot=[0.0, 29.02, -4.98]  cubes=2
          eyes_shock  pivot=[0.0, 29.02, -4.98]  cubes=2
          eyes_dizzy  pivot=[0.0, 29.02, -4.98]  cubes=2
          face_red  pivot=[0.0, 28.1, -4.94]  cubes=2
          tears  pivot=[0.0, 28.1, -4.98]  cubes=4
          sweat  pivot=[3.68, 30.86, -4.43]  cubes=2
          mochi_in_mouth  pivot=[0.0, 27.65, -3.51]  cubes=9
          mochi_stretch  pivot=[0.0, 28.06, -3.51]  cubes=1
          mochi_tip  pivot=[0.0, 28.06, -3.51]  cubes=3
          mouth_center  pivot=[0.0, 24.19, -5.35]
          mouth_forward  pivot=[0.0, 24.19, -12.71]
          headband  pivot=[0.0, 31.78, -0.75]  cubes=20
          steam  pivot=[0.0, 29.94, -0.75]  cubes=9
          stun_stars  pivot=[0.0, 29.48, -0.75]  cubes=6
          jaw_hinge  pivot=[0.0, 26.26, 0.17]  cubes=2
      bundle  pivot=[0.0, 17.0, 3.5]
        bundle_cloth  pivot=[0.0, 19.0, 4.5]  cubes=9
        food_daikon  pivot=[-6.0, 19.0, 12.0]  cubes=5
        food_fish  pivot=[5.5, 19.0, 12.0]  cubes=4
        food_bale  pivot=[0.0, 7.0, 9.0]  cubes=13
      loot  pivot=[0.0, 17.0, 0.0]  cubes=5
      zunda_body  pivot=[0.0, 17.0, 0.0]  cubes=9
      mochi_body  pivot=[0.0, 17.0, 0.0]  cubes=6
  effects  pivot=[0.0, 0.0, 0.0]
    mochi_feet_right  pivot=[3.0, 15.0, -0.5]  cubes=3
    mochi_strand_right  pivot=[3.0, 15.2, -0.5]  cubes=1
    zunda_feet_right  pivot=[3.0, 15.0, -0.5]  cubes=3
    mochi_feet_left  pivot=[-3.0, 15.0, -0.5]  cubes=3
    mochi_strand_left  pivot=[-3.0, 15.2, -0.5]  cubes=1
    zunda_feet_left  pivot=[-3.0, 15.0, -0.5]  cubes=3
```

## winter_bandit_sled (ソリ引き野盗) — 67ボーン

```
root  pivot=[0.0, 0.0, 0.0]
  thigh_right  pivot=[3.0, 11.5, 0.0]  cubes=2
    shin_right  pivot=[3.0, 6.5, 0.0]  cubes=1
      foot_right  pivot=[3.0, 2.5, 0.0]  cubes=3
  thigh_left  pivot=[-3.0, 11.5, 0.0]  cubes=2
    shin_left  pivot=[-3.0, 6.5, 0.0]  cubes=1
      foot_left  pivot=[-3.0, 2.5, 0.0]  cubes=3
  body  pivot=[0.0, 11.5, 0.0]  cubes=1
    waist  pivot=[0.0, 13.0, 0.0]  cubes=2
      sash_tail  pivot=[2.6, 12.0, -4.0]  cubes=2
      hem_front_right  pivot=[3.0, 13.0, -3.25]  cubes=2
      hem_front_left  pivot=[-3.0, 13.0, -3.25]  cubes=2
      hem_back  pivot=[0.0, 13.0, 3.25]  cubes=1
    chest  pivot=[0.0, 14.0, 0.0]  cubes=11
      upper_arm_right  pivot=[6.5, 20.0, 0.0]  cubes=2
        forearm_right  pivot=[7.25, 15.0, 0.0]  cubes=3
          hand_right  pivot=[7.25, 10.75, 0.0]  cubes=2
            item_right  pivot=[7.25, 9.25, -0.25]
      upper_arm_left  pivot=[-6.5, 20.0, 0.0]  cubes=2
        forearm_left  pivot=[-7.25, 15.0, 0.0]  cubes=3
          hand_left  pivot=[-7.25, 10.75, 0.0]  cubes=2
            item_left  pivot=[-7.25, 9.25, -0.25]
      neck  pivot=[0.0, 21.0, 0.0]  cubes=1
        head  pivot=[0.0, 23.5, -0.75]  cubes=9
          mouth_back  pivot=[0.0, 24.88, 0.17]  cubes=1
          mouth_inner  pivot=[0.0, 26.26, -0.75]  cubes=1
          upper_teeth  pivot=[0.0, 26.26, -4.71]  cubes=5
          cheek_right  pivot=[4.14, 25.11, -2.13]  cubes=1
          cheek_left  pivot=[-4.14, 25.11, -2.13]  cubes=1
          jaw  pivot=[0.0, 26.26, 0.17]  cubes=8
            lower_teeth  pivot=[0.0, 25.57, -4.43]  cubes=3
            tongue  pivot=[0.0, 25.62, -0.29]  cubes=1
          eye_right  pivot=[2.3, 29.02, -5.35]  cubes=1
          eye_left  pivot=[-2.3, 29.02, -5.35]  cubes=1
          eyelids  pivot=[0.0, 30.49, -5.63]  cubes=2
          eyebrow_right  pivot=[2.3, 30.86, -5.72]  cubes=1
          eyebrow_left  pivot=[-2.3, 30.86, -5.72]  cubes=1
          nose  pivot=[0.0, 28.1, -5.35]  cubes=2
          eyes_happy  pivot=[0.0, 29.02, -4.98]  cubes=2
          eyes_shock  pivot=[0.0, 29.02, -4.98]  cubes=2
          eyes_dizzy  pivot=[0.0, 29.02, -4.98]  cubes=2
          face_red  pivot=[0.0, 28.1, -4.94]  cubes=3
          tears  pivot=[0.0, 28.1, -4.98]  cubes=4
          sweat  pivot=[3.68, 30.86, -4.43]  cubes=2
          mochi_in_mouth  pivot=[0.0, 27.65, -3.51]  cubes=9
          mochi_stretch  pivot=[0.0, 28.06, -3.51]  cubes=1
          mochi_tip  pivot=[0.0, 28.06, -3.51]  cubes=3
          mouth_center  pivot=[0.0, 24.19, -5.35]
          mouth_forward  pivot=[0.0, 24.19, -12.71]
          headband  pivot=[0.0, 31.78, -0.75]  cubes=14
          steam  pivot=[0.0, 29.94, -0.75]  cubes=9
          stun_stars  pivot=[0.0, 29.48, -0.75]  cubes=6
          jaw_hinge  pivot=[0.0, 26.26, 0.17]  cubes=2
      rope_coil  pivot=[0.0, 18.5, 3.8]  cubes=5
      rope_grip  pivot=[0.0, 18.0, -4.0]  cubes=8
        rope_tail  pivot=[0.0, 13.5, 4.0]  cubes=2
          rope_tail_end  pivot=[0.0, 13.5, 8.6]  cubes=3
      loot  pivot=[0.0, 17.0, 0.0]  cubes=5
      zunda_body  pivot=[0.0, 17.0, 0.0]  cubes=9
      mochi_body  pivot=[0.0, 17.0, 0.0]  cubes=6
  effects  pivot=[0.0, 0.0, 0.0]
    mochi_feet_right  pivot=[3.0, 15.0, -0.5]  cubes=3
    mochi_strand_right  pivot=[3.0, 15.2, -0.5]  cubes=1
    zunda_feet_right  pivot=[3.0, 15.0, -0.5]  cubes=3
    mochi_feet_left  pivot=[-3.0, 15.0, -0.5]  cubes=3
    mochi_strand_left  pivot=[-3.0, 15.2, -0.5]  cubes=1
    zunda_feet_left  pivot=[-3.0, 15.0, -0.5]  cubes=3
```

## bandit_sled (略奪用ソリ) — 14ボーン

```
root  pivot=[0.0, 0.0, 0.0]
  sled  pivot=[0.0, 4.0, 0.0]  cubes=25
    runner_right  pivot=[8.5, 1.0, 0.0]  cubes=9
    runner_left  pivot=[-8.5, 1.0, 0.0]  cubes=9
    tow_rope  pivot=[0.0, 8.25, -20.5]  cubes=3
    cargo  pivot=[0.0, 7.25, 0.0]
      cargo_bale_a  pivot=[-0.5, 7.25, 9.0]  cubes=7
      cargo_firewood  pivot=[0.0, 7.25, -6.5]  cubes=12
      cargo_sack  pivot=[-4.0, 7.25, 2.0]  cubes=6
      cargo_bale_b  pivot=[-0.5, 13.0, 9.5]  cubes=8
      cargo_furoshiki  pivot=[3.75, 7.25, 2.0]  cubes=5
      cargo_barrel  pivot=[3.5, 13.75, -4.0]  cubes=5
      cargo_box  pivot=[-4.0, 13.75, -6.0]  cubes=14
      lashing  pivot=[0.0, 7.25, 2.0]  cubes=6
```

## yukioni (雪鬼) — 79ボーン

```
root  pivot=[0.0, 0.0, 0.0]
  pelvis  pivot=[0.0, 36.0, 2.0]  cubes=1
    shimenawa  pivot=[0.0, 43.0, 1.0]  cubes=7
      shide_1  pivot=[-15.0, 40.0, -16.6]  cubes=1
      shide_2  pivot=[15.0, 40.0, -16.6]  cubes=1
    loincloth_front  pivot=[0.0, 40.0, -12.0]  cubes=2
    loincloth_right  pivot=[14.0, 40.0, -10.0]  cubes=1
    loincloth_left  pivot=[-14.0, 40.0, -10.0]  cubes=1
    loincloth_back  pivot=[0.0, 41.0, 13.0]  cubes=1
    spine  pivot=[0.0, 44.0, 2.0]  cubes=1
      chest  pivot=[0.0, 56.0, 2.0]  cubes=14
        back_ice  pivot=[0.0, 82.0, 12.0]  cubes=12
        neck  pivot=[0.0, 73.0, -8.0]  cubes=1
          head  pivot=[0.0, 73.0, -14.0]  cubes=17
            eye_right  pivot=[6.0, 74.5, -31.5]  cubes=1
            eyebrow_right  pivot=[6.5, 79.0, -34.5]  cubes=2
            cheek_right  pivot=[9.0, 69.0, -30.0]  cubes=1
            eye_left  pivot=[-6.0, 74.5, -31.5]  cubes=1
            eyebrow_left  pivot=[-6.5, 79.0, -34.5]  cubes=2
            cheek_left  pivot=[-9.0, 69.0, -30.0]  cubes=1
            puff_right  pivot=[5.0, 75.0, -23.0]  cubes=3
            puff_left  pivot=[-5.0, 75.0, -23.0]  cubes=3
            mouth_inner  pivot=[0.0, 67.0, -24.0]  cubes=1
            mouth_back  pivot=[0.0, 63.0, -18.0]  cubes=1
            upper_teeth  pivot=[0.0, 67.0, -29.0]  cubes=6
            jaw  pivot=[0.0, 67.0, -18.0]  cubes=5
              beard  pivot=[0.0, 58.5, -29.0]  cubes=2
              lower_teeth  pivot=[0.0, 66.0, -31.0]  cubes=6
              tongue  pivot=[0.0, 65.0, -19.0]  cubes=1
                yakimochi  pivot=[0.0, 67.0, -28.0]  cubes=3
            hair_top  pivot=[0.0, 84.0, -22.0]  cubes=3
            hair_right  pivot=[12.5, 83.0, -20.0]  cubes=3
            hair_left  pivot=[-12.5, 83.0, -20.0]  cubes=3
            hair_back  pivot=[0.0, 85.0, -13.0]  cubes=1
            horn_right  pivot=[8.0, 84.0, -26.0]  cubes=4
            horn_left  pivot=[-8.0, 84.0, -26.0]  cubes=3
            eyes_shock  pivot=[0.0, 74.0, -30.8]  cubes=2
            eyes_closed  pivot=[0.0, 74.0, -30.8]  cubes=2
            eyes_dizzy  pivot=[0.0, 74.0, -30.8]  cubes=2
            eyes_squeeze  pivot=[0.0, 74.0, -30.8]  cubes=2
            mochi_in_mouth  pivot=[0.0, 73.0, -23.0]  cubes=9
            mochi_stretch  pivot=[0.0, 71.0, -18.0]  cubes=3
            mochi_stretch_b  pivot=[0.0, 71.0, -18.0]  cubes=3
            mochi_tip  pivot=[0.0, 71.0, -18.0]  cubes=3
            steam  pivot=[0.0, 89.0, -20.0]  cubes=9
            blizzard  pivot=[0.0, 64.0, -30.0]  cubes=7
            mouth_center  pivot=[0.0, 64.0, -31.0]
            mouth_forward  pivot=[0.0, 64.0, -47.0]
            zunda_face  pivot=[0.0, 79.0, -26.0]  cubes=6
        upper_arm_right  pivot=[27.0, 68.0, 0.0]  cubes=3
          forearm_right  pivot=[31.0, 45.0, 1.0]  cubes=6
            hand_right  pivot=[32.0, 22.0, 0.0]  cubes=1
              fingers_right  pivot=[32.0, 13.0, -10.0]  cubes=8
              thumb_right  pivot=[24.0, 17.0, -6.0]  cubes=2
              zunda_hand  pivot=[32.0, 16.0, -1.0]  cubes=4
            icicles_right  pivot=[31.0, 40.0, 9.0]  cubes=3
        upper_arm_left  pivot=[-27.0, 68.0, 0.0]  cubes=5
          forearm_left  pivot=[-31.0, 45.0, 1.0]  cubes=6
            hand_left  pivot=[-32.0, 22.0, 0.0]  cubes=1
              fingers_left  pivot=[-32.0, 13.0, -10.0]  cubes=8
              thumb_left  pivot=[-24.0, 17.0, -6.0]  cubes=2
        pauldron_right  pivot=[27.0, 68.0, 0.0]  cubes=4
        zunda  pivot=[0.0, 62.0, -6.0]  cubes=6
    thigh_right  pivot=[12.0, 36.0, 2.0]  cubes=1
      shin_right  pivot=[13.0, 20.0, 2.0]  cubes=2
        foot_right  pivot=[13.0, 6.0, 2.0]  cubes=5
    thigh_left  pivot=[-12.0, 36.0, 2.0]  cubes=1
      shin_left  pivot=[-13.0, 20.0, 2.0]  cubes=2
        foot_left  pivot=[-13.0, 6.0, 2.0]  cubes=5
  snowball  pivot=[0.0, 44.0, 1.0]  cubes=5
  effects  pivot=[0.0, 0.0, 0.0]
    snow_pile  pivot=[0.0, -16.0, -34.0]  cubes=9
    mound_top  pivot=[0.0, -26.0, -4.0]  cubes=9
    mound_right  pivot=[26.0, -26.0, 2.0]  cubes=9
    mound_left  pivot=[-26.0, -26.0, 0.0]  cubes=9
    mound_front  pivot=[2.0, -26.0, -28.0]  cubes=9
    mound_back  pivot=[0.0, -26.0, 25.0]  cubes=6
    mochi_foot_right  pivot=[13.0, -8.0, -3.0]  cubes=3
    mochi_foot_left  pivot=[-13.0, -8.0, -3.0]  cubes=3
```
