# BetterModel 3.8.0 API 実物検証リファレンス

> Gradle キャッシュ内の実物 JAR に対して `jar tf` / `javap -public` を実行して確認したシグネチャのみを記録。
> - `io.github.toxicity188:bettermodel-api:3.8.0` (`bettermodel-api-3.8.0.jar`)
> - `io.github.toxicity188:bettermodel-bukkit-api:3.8.0` (`bettermodel-bukkit-api-3.8.0.jar`)

## 1. エントリポイント
`kr.toxicity.model.api.BetterModel`
- `public static Optional<ModelRenderer> model(String name)`
- `public static ModelRenderer modelOrNull(String name)`
- `public static Collection<ModelRenderer> models()`
- `public static Set<String> modelKeys()`
- `public static Optional<EntityTrackerRegistry> registry(UUID uuid)`
- `public static EntityTrackerRegistry registryOrNull(UUID uuid)`

## 2. Bukkit アダプタ
`kr.toxicity.model.api.bukkit.platform.BukkitAdapter`
- `public static PlatformEntity adapt(org.bukkit.entity.Entity)`
- `public static PlatformLivingEntity adapt(org.bukkit.entity.LivingEntity)`
- `public static PlatformLocation adapt(org.bukkit.Location)`
- `public static PlatformWorld adapt(org.bukkit.World)`
- `public static PlatformPlayer adapt(org.bukkit.entity.Player)`

## 3. モデルレンダラー
`kr.toxicity.model.api.data.renderer.ModelRenderer`
- `public String name()`
- `public Optional<BlueprintAnimation> animation(String name)`
- `public Map<String, BlueprintAnimation> animations()`
- `public EntityTracker getOrCreate(PlatformEntity)`
- `public EntityTracker getOrCreate(PlatformEntity, TrackerModifier)`
- `public EntityTracker getOrCreate(PlatformEntity, TrackerModifier, Consumer<EntityTracker>)`
- `public DummyTracker create(PlatformLocation)`
- `public DummyTracker create(PlatformLocation, TrackerModifier)`
- `public DummyTracker create(PlatformLocation, TrackerModifier, Consumer<DummyTracker>)`

## 4. トラッカー共通・実装クラス
`kr.toxicity.model.api.tracker.Tracker` (implements `AutoCloseable`)
- `public void close()` / `public void despawn()` / `public boolean isClosed()`
- `public ModelScaler scaler()` / `public void scaler(ModelScaler)`
- `public abstract PlatformLocation location()`
- `public boolean animate(String)`
- `public boolean animate(String, AnimationModifier)`
- `public boolean animate(BlueprintAnimation, AnimationModifier)`
- `public boolean animate(BlueprintAnimation, AnimationModifier, Runnable)`
- `public boolean replace(String, String, AnimationModifier)`
- `public boolean replace(String, BlueprintAnimation, AnimationModifier)`
- `public boolean stopAnimation(String)`
- `public RenderedBone bone(String)` / `public Collection<RenderedBone> bones()`
- `public ModelRenderer renderer()`
- `public void update(TrackerUpdateAction)`

`kr.toxicity.model.api.tracker.EntityTracker extends Tracker`
- `public void hideOption(EntityHideOption)` / `public EntityHideOption hideOption()`
- `public void refresh()` / `public void updateBaseEntity()`
- `public EntityTrackerRegistry registry()`
- `public PlatformLocation location()`

`kr.toxicity.model.api.tracker.DummyTracker extends Tracker`
- `public void location(PlatformLocation)`
- `public PlatformLocation location()`
- `public void spawn(PlatformPlayer)`

`kr.toxicity.model.api.tracker.EntityHideOption`
- `public static final EntityHideOption DEFAULT`
- `public static final EntityHideOption FALSE`
- `public EntityHideOption(boolean equipment, boolean fire, boolean visibility, boolean glowing)`

`kr.toxicity.model.api.tracker.ModelScaler`
- `public static ModelScaler defaultScaler()`
- `public static ModelScaler entity()`
- `public static ModelScaler value(float)`

`kr.toxicity.model.api.tracker.TrackerModifier`
- `public static final TrackerModifier DEFAULT`
- `public TrackerModifier(boolean sightTrace, boolean damageAnimation, boolean damageTint)`

## 5. アニメーション関連
`kr.toxicity.model.api.data.blueprint.BlueprintAnimation`
- `public String name()`
- `public AnimationIterator.Type loop()`
- `public float length()`
- `public boolean override()`

`kr.toxicity.model.api.animation.AnimationIterator$Type`
- `PLAY_ONCE`, `LOOP`, `HOLD_ON_LAST`

`kr.toxicity.model.api.animation.AnimationModifier`
- `public static AnimationModifier.Builder builder()`
  - `.type(AnimationIterator.Type)`
  - `.override(Boolean)`
  - `.speed(float)`
  - `.start(int)` / `.end(int)` / `.priority(int)`
  - `.build()`

## 6. ボーン座標取得
`kr.toxicity.model.api.bone.RenderedBone`
- `public org.joml.Vector3f worldPosition()`
- `public org.joml.Vector3f worldRotation()`
- `public BoneName name()`
