# JAWMS Addon Development

This is the canonical integration guide for Just Another Wizardry Mana System. JAWMS exposes Java 8 API types in these two package trees only:

- `com.mahghuuuls.jawms.api` for logical-server mana operations, modifier providers, state changes, and tooltip formatting.
- `com.mahghuuuls.jawms.api.client` for immutable synchronized client values and HUD replacement.

Types under `com.mahghuuuls.jawms.internal` are implementation details and carry no compatibility promise.

## Setup

JAWMS `1.6.1` provides API `1.10`. Depend on the full JAWMS mod. [API History](API-HISTORY.md) records earlier releases and their API versions.

Once published, find `jawms-1.6.1.jar` on the JAWMS Files page and put its numeric CurseForge file ID in your addon's `gradle.properties`.

```properties
jawms_curseforge_file=REPLACE_WITH_NUMERIC_FILE_ID
```

Use the numeric file ID for the Gradle coordinate and the mod version for Forge dependency metadata. Add the following repositories to a [CleanroomMC ForgeDevEnv](https://github.com/CleanroomMC/ForgeDevEnv) project.

```groovy
repositories {
    maven {
        name 'CleanroomMC Maven'
        url 'https://maven.cleanroommc.com'
    }
    exclusiveContent {
        forRepository {
            maven {
                name 'CleanroomMC CurseMaven'
                url 'https://curse.cleanroommc.com'
            }
        }
        filter {
            includeGroup 'curse.maven'
        }
    }
}
```

Then add the dependencies:

```groovy
dependencies {
    implementation rfg.deobf(
            "curse.maven:just-another-wizardry-mana-system-1643697:${jawms_curseforge_file}"
    )
    runtimeOnly rfg.deobf(
            'curse.maven:electroblobs-wizardry-265642:10632523'
    )
    runtimeOnly 'zone.rong:mixinbooter:11.8'
}
```

Declare the runtime requirements in the addon's Forge metadata. The `@Mod` declaration is authoritative during loading:

```java
@Mod(
        modid = "exampleaddon",
        name = "Example JAWMS Addon",
        version = "1.0.0",
        dependencies = "required-after:jawms@[1.6.1,);"
                + "required-after:ebwizardry@[4.3.20,);"
                + "required-after:mixinbooter@[10.7,)"
)
public final class ExampleAddon {
}
```

Also list the three ranges in `mcmod.info` if that file is part of the project:

```json
"requiredMods": [
  "jawms@[1.6.1,)",
  "ebwizardry@[4.3.20,)",
  "mixinbooter@[10.7,)"
]
```

Declare Wizardry and MixinBooter explicitly on standard Forge. CurseMaven coordinates alone do not install these dependencies. This example uses open runtime minimums of JAWMS `1.6.1`, Wizardry `4.3.20`, and MixinBooter `10.7`. An open range allows later versions to load under Forge's dependency check. Keep development artifacts pinned to exact coordinates for reproducible builds. JAWMS builds against MixinBooter `11.8`. Cleanroom supplies its own MixinBooter compatibility identity.

If addon source directly uses Wizardry types exposed by the server API, such as `Spell` or `Element`, change the Wizardry declaration from `runtimeOnly` to `implementation` while keeping the same deobfuscated coordinate. The replacement-HUD-only example does not directly use those types, so `runtimeOnly` is sufficient there.

For a ForgeDevEnv addon that does not use its own Mixins, make both settings explicit in `gradle.properties`:

```properties
use_mixins = false
mixin_configs =
```

Leaving the template's example `mixin_configs` name non-empty can put a nonexistent config in the addon JAR manifest. Because JAWMS brings MixinBooter into the runtime, that invalid entry is discovered even when the addon does not use Mixins.

## Server API Quick Start

All `IManaService` methods require a logical-server player and the Minecraft server thread. Current mana is server-authoritative; client values are display-only.

```java
private static final ResourceLocation POTION_RESTORE =
        new ResourceLocation("exampleaddon", "potion_restore");

public void restoreFromPotion(EntityPlayer player) {
    ManaMutationResult result = ManaApi.getManaService()
            .restoreMana(player, 20, POTION_RESTORE);
    int restored = result.getActualAmount();
}
```

Mutation amounts and maximum mana are whole `int` mana points; fractional maximum mana is not part of the API. `setCurrentMana` clamps to the effective maximum, `restoreMana` restores up to the requested amount, `consumeMana` consumes the exact amount or changes nothing, and `drainMana` drains up to the requested amount. Every mutation needs a namespaced cause, applies to Creative players, synchronizes automatically, and does not start the post-cast regeneration delay.

`setCurrentMana`, `restoreMana`, and `drainMana` return successful `NONE`, including clamped or bounded no-ops. An affordable `consumeMana`, including consuming zero, also returns successful `NONE`; an exact consume that cannot be paid returns unsuccessful `INSUFFICIENT_MANA` without changing state. The service does not otherwise return `REJECTED`.

For external accounting, use `getActualAmount()`, not the requested amount. It is the non-negative amount that JAWMS actually committed after bounds. `getActualDelta()` is signed from the player's perspective: restoration is positive, consumption or draining is negative, and a no-op is zero. JAWMS cannot make a separate addon currency, cooldown, durability, or item mutation atomic with mana; apply that external change from the actual committed result and define the addon's own recovery behavior if its later operation fails.

| Operation | Ordinary result |
| --- | --- |
| `setCurrentMana` | Successful `NONE`; the requested value is bounded to the effective maximum. |
| `restoreMana` | Successful `NONE`; the actual increase can be zero at full mana or smaller than requested near full mana. |
| `consumeMana` | Successful `NONE` for an affordable exact amount, including zero; otherwise unsuccessful `INSUFFICIENT_MANA` with no state change. |
| `drainMana` | Successful `NONE`; drains up to the request and can report a smaller or zero actual amount. |

Invalid amounts or causes, wrong logical side or thread, a missing capability, mutation during provider evaluation, mutation-depth overflow, and setting current mana below an active reservation remain exceptions rather than ordinary failure results.

### Starting Regeneration Lockout

An ability that should pause mana regeneration like a successful cast can request the currently accepted duration without simulating or charging a spell:

```java
private static final ResourceLocation ABILITY_CAUSE =
        new ResourceLocation("exampleaddon", "special_ability");

long appliedTicks = ManaApi.getManaService()
        .startRegenerationLockout(player, ABILITY_CAUSE);
```

The operation starts or restarts the countdown, works for Creative players, publishes the supplied cause, and returns the duration captured before event listeners run. If the effective duration is zero, it clears an active countdown or does nothing when already inactive. It does not evaluate providers, alter mana or hunger, reserve payment, simulate a spell, or change continuous-cast state. As with other mutations, call it only for a logical-server player on the server thread and not during provider evaluation.

### Configured Flask Snapshot

`ManaApi.getConfiguredFlaskSnapshot()` returns the accepted ordinary Wizardry flask restoration values only on the active logical-server thread. Other threads receive `ConfiguredFlaskSnapshot.unavailable()`. Client presentation code must call `ClientManaApi.getConfiguredFlaskSnapshot()` instead. Always check `isAvailable()` before reading the three values; an unavailable snapshot is not three configured zero-value flasks.

The client snapshot is unavailable before the first accepted gameplay-rules synchronization, becomes available atomically with one connection-local rules revision, and becomes unavailable again on disconnect. Its revision is an accepted identity, not a clock. Compare known revisions only within the current connection. The snapshot reads accepted JAWMS rules and never consults or exposes Wizardry's mutable flask enum.

### Directional Lockout Helpers

`ManaContribution.Builder.flatLockoutIncreaseSeconds(value)` adds a non-negative number of seconds to the post-cast regeneration delay. `flatLockoutReductionSeconds(value)` subtracts a non-negative number of seconds. They are directional clarity helpers for the same signed `flatLockoutSeconds` field, so the last of these three builder calls wins. Percentage lockout increase and reduction keep their existing independent fields and arithmetic.

Subscribe to `ManaStateChangeEvent` on the ordinary Forge event bus to observe committed logical-server changes. It provides immutable old/new state, actual current-mana delta, cause, and the affected server player. The event is not a client notification and is not cancellable.

### Modifier Providers

Register providers during Forge pre-initialization or initialization. Provider IDs are globally unique, evaluation order is provider-ID order, duplicate IDs fail, and registration closes at load-complete.

Implementing `IItemManaModifierProvider` or `IContextualManaModifierProvider` does not register anything by itself. Every provider must be passed explicitly to the matching `ManaApi.register...Provider` method during the open registration window.

```java
@Mod.EventHandler
public void preInit(FMLPreInitializationEvent event) {
    ManaApi.registerItemProvider(
            new ResourceLocation("exampleaddon", "mana_ring"),
            ModItems.MANA_RING,
            (player, context) -> ManaContribution.builder()
                    .flatMaximumMana(10)
                    .regenerationIncrease(25.0D)
                    .build()
    );
}
```

An item provider is evaluated only for an active armor, main-hand, offhand, or available Baubles slot containing its target item. `ManaItemContext` supplies a defensive stack copy, `ManaSlotCategory`, and a stable index for that category. A contextual provider contributes player-wide state such as an active potion effect or enchantment:

```java
ManaApi.registerContextualProvider(
        new ResourceLocation("exampleaddon", "mana_effect"),
        player -> player.isPotionActive(ModPotions.MANA_SURGE)
                ? ManaContribution.builder().flatRegeneration(1.5D).build()
                : ManaContribution.EMPTY
);
```

### Mana Profile Readiness

Use `ManaApi.registerReadinessProvider(id)` during the open provider registration window when your addon must finish evaluating a player's bonuses before JAWMS can accept the mana profile. Keep the returned `ManaReadinessProvider` handle. An enabled readiness provider owes a complete contribution for each eligible player, including players with no bonus. Use ordinary item or contextual providers for bonuses JAWMS can evaluate directly.

On the logical server thread, call `getGeneration(player)` to obtain the opaque token for the exact player and lifecycle. Capture it for the work you are about to complete. An empty result means there is no publication token for that provider and player at that point. A reconnect, replacement, or dimension transfer can retire the old token even if the player UUID stays the same. Server policy can also revoke the provider's slot. Acquire a new token when the provider becomes eligible again. Keep tokens and revisions in memory and scoped to the exact player and generation.

After your addon verifies a complete group, call `completeInitial(player, generation, contribution)` once. Use `ManaContribution.EMPTY` for a verified empty group. For an unchanged group, publish the complete carried contribution only after verifying it for the current player and context. A failed or incomplete group remains unpublished. If your addon uses callbacks to build a group, keep track of failures even when a later evaluation fires no callbacks.

```java
ManaReadinessProvider provider = ManaApi.registerReadinessProvider(
        new ResourceLocation("exampleaddon", "gear_bonus"));

// Later, on the server thread, capture the token before reconciling the group.
Optional<ManaProfileGeneration> token = provider.getGeneration(player);
if (token.isPresent()) {
    ManaProfileGeneration generation = token.get();
    // Once reconciliation verifies the full group for this player and token:
    ManaContributionPublicationResult receipt =
            provider.completeInitial(player, generation, verifiedGroup);
    if (receipt.getStatus() == ManaContributionPublicationStatus.INITIAL_RECORDED) {
        // Store generation and receipt.getRevision().getAsLong() for later updates.
    }
}
```

The example shows registration and publication separately. If reconciliation spans callbacks, acquire the token before reconciliation and keep it with that work. A successful receipt records one provider's contribution. JAWMS first accepts the profile on the server END tick once the player context is valid and all applicable providers have supplied complete groups. Providers that opt into first-acceptance verification must also approve the exact candidate.

For a later change in the same generation, use `update(player, generation, lastRecordedRevision, contribution)` with the complete replacement group. Save the revision from each successful receipt. A valid empty update can lower current mana if the new maximum is lower. For example, removing a real `+20` bonus can change `110/120` to `100/100`.

If your recorded group becomes invalid before the profile is first accepted, call `suspend(player, generation, lastRecordedRevision)` on the logical server thread. Your provider stays required, and JAWMS keeps the original 100-running-tick deadline and saved mana. Use the revision from the `SUSPENDED` receipt with `update` once you verify the full replacement group. Recovery can occur after the original deadline. Use `ManaContribution.EMPTY` with `update` when you have verified that the player has no bonus. Calling `suspend` again with the current suspended revision returns that same revision.

| Publication status | Meaning |
| --- | --- |
| `INITIAL_RECORDED`, `UPDATE_RECORDED` | The group was recorded. The receipt contains the new positive revision. |
| `ALREADY_COMPLETED`, `INITIAL_REQUIRED` | Initial publication already exists, or the operation needs a recorded contribution first. |
| `REVISION_MISMATCH`, `STALE_GENERATION` | The expected revision or generation no longer matches. Reconcile current state before submitting new work. |
| `INAPPLICABLE`, `BUSY` | The provider cannot publish for this player, or the call reached a guarded operation. A busy result records no group. Resume only from a valid server-thread callback with a current complete group. |
| `SUSPENDED` | The group is suspended. The receipt contains the revision to use for recovery. |
| `ALREADY_ACCEPTED` | The profile has already been accepted. Publish a verified change through the usual provider methods. |

`ManaApi.getProfileReadiness(player)` reports `LEGACY` for ordinary evaluation, `READY` for an accepted managed profile, `PENDING` during the initial hold, or `UNAVAILABLE` after the deadline or loss of a usable lifecycle context. While held, valid existing reads return a compatibility view with zero current mana, the configured base maximum, zero regeneration and lockout, inactive gates, and neutral cost modifiers. Valid writes return `PROFILE_NOT_READY` with zero delta and equal before/after views. Lockout requests return zero. Held writes are rejected immediately. Readiness does not change normal argument, side, thread, or re-entry validation. Profile explanations still require an accepted profile for the current generation.

If any applicable group is missing or a verifier still blocks acceptance at 100 running server ticks, JAWMS records an unavailable outcome and continues to save the held balance. A valid complete candidate for the current context can recover the same generation. Client snapshots and the mana bar are unavailable during the hold. Enabling a provider for an already accepted player keeps the existing profile usable while the provider prepares its first group. The next managed lifecycle waits for all applicable groups. Players in the ordinary lane keep the existing read, mutation, and synchronization behavior.

Operators can set `-Djawms.debugManaReadiness=true` on the server to enable `MANA_PROFILE_ACCEPTED` logging. Each managed first acceptance records the player UUID, lifecycle, generation, accepting path, saved input when present, accepted current and maximum, and rules revision. With 110 saved and a complete maximum of 120, verify `input=110 current=110 maximum=120` on reconnect and cold restart. Detail is off by default. Attributed unavailability is logged separately.

#### First-Acceptance Verification

Use the two-argument registration overload when your addon needs to confirm that its recorded group still matches settled addon state just before first acceptance. For example, register a method reference to your addon's read-only lookup:

```java
ManaReadinessProvider provider = ManaApi.registerReadinessProvider(
        new ResourceLocation("exampleaddon", "gear_bonus"),
        settlements::matchesSettledContribution);
```

The method implements `ManaFirstAcceptanceVerifier.verify(player, generation, publicationRevision, contribution)`. JAWMS calls it synchronously on the logical server thread for a complete candidate. It receives the exact live player, the provider's generation token and recorded revision, and the immutable contribution used by that candidate, including `ManaContribution.EMPTY`. Return `true` only when all normalized values match your current settled group for that player and publication. Keep the check to a bounded local read. Publish, suspend, obtain new generation tokens, invalidate caches, mutate gameplay state, schedule work, and perform I/O outside this callback.

Returning `false` or throwing a runtime exception blocks that acceptance attempt while preserving the recorded revision and saved mana. JAWMS retries against the current candidate and retains the original 100-running-server-tick deadline. If the same group becomes confirmable, a fresh `true` can allow acceptance on the same revision. If the group changed, publish the complete replacement through `update` outside the callback and use the `UPDATE_RECORDED` revision for the next check. JAWMS can accept the same generation after the timeout once its complete candidate passes verification.

JAWMS runs these checks only until that generation first accepts. Ordinary updates to an accepted profile use the existing provider path. The one-argument registration continues to support providers whose completed publication is sufficient.

### Invariant Provider Previews

An item provider whose complete contribution is identical for every matching stack, player, slot, and item state may opt into automatic presentation by using the four-argument registration overload:

```java
ManaContribution preview = ManaContribution.builder()
        .flatMaximumMana(10)
        .regenerationIncrease(25.0D)
        .build();

ManaApi.registerItemProvider(
        new ResourceLocation("exampleaddon", "mana_ring"),
        ModItems.MANA_RING,
        (player, context) -> preview,
        preview
);
```

The preview is an invariant presentation promise, not a cached provider result and not proof that the item is equipped. Omit it for contributions that depend on the player, slot, NBT, metadata, or other changing state. Existing three-argument providers retain their gameplay behavior and receive no automatic preview. Tooltip rendering, synchronization, preview publication, replacement, and clearing invoke providers zero additional times.

JAWMS accepts previews only for registered item-provider identities. `setItemProviderContributionPreview` and `clearItemProviderContributionPreview` are logical-server-thread presentation operations for an active server; they do not alter gameplay evaluation. Accepted non-neutral previews are synchronized under the gameplay-rules revision. Disabled providers, configured or enabled generated overrides, matching exact-metadata overrides, neutral values, invalid or unavailable declarations, and cleared previews are omitted. Exact-metadata configuration suppresses only that metadata; other variants may retain the provider preview.

JAWMS appends applicable configured contributions followed by eligible provider previews in provider-ID order as one contiguous final JAWMS section after ordinary Forge tooltip-event subscribers return. This guarantees ordering relative to ordinary subscribers, not precedence over another coremod or Mixin that also modifies `ItemStack.getTooltip` afterward. JAWMS never discovers, moves, or rewrites addon-owned tooltip lines. Seeing a preview on an unequipped stack is informational and does not apply its contribution.

Provider callbacks run on the logical server and must be deterministic, side-effect-free, and reasonably cheap. They may query JAWMS, but must not mutate mana or call `invalidateModifierCache` from inside evaluation. Return one complete immutable contribution. Returning `null` or throwing a runtime exception invalidates only that provider result and caches the failure for the rest of the evaluation tick.

`ManaApi.getRegisteredProviders()` returns an immutable, provider-ID-sorted snapshot of accepted registrations. Each `ManaProviderDescriptor` exposes the provider ID and kind. Item descriptors expose a target item registry ID when known; call `hasKnownTargetItemId()` before `getTargetItemId()`. `ManaApi.isProviderRegistrationFrozen()` reports whether load-complete has closed registration.

Use these refresh operations only for addon state that JAWMS cannot otherwise observe:

- Call `ManaApi.invalidateModifierCache(player)` **after** the authoritative addon state has changed. This invalidates immediately in the current server tick and clears any older deferred request for that player.
- Call `ManaApi.markModifierCacheDirty(player)` from a callback that runs **before** the authoritative addon state changes. Duplicate requests coalesce by player UUID, do not evaluate providers synchronously, and are consumed before that player's next server END-tick profile evaluation. A dirty request made after an immediate invalidation still schedules one later refresh.

Both operations require a logical-server player on the Minecraft server thread and reject calls during provider evaluation. Logout, clone/respawn, dimension change, and server shutdown discard pending refresh state. Ordinary equipment changes and normal next-tick evaluation already refresh profiles, so do not request an extra refresh for them.

Potion transitions need special timing in Forge 1.12.2. `PotionAddedEvent` is posted before a new effect is inserted or an existing amplifier/duration is combined. Uncancelled `PotionRemoveEvent` and `PotionExpiryEvent` are also posted before removal. For a logical-server `EntityPlayerMP`, call `markModifierCacheDirty` from those pre-transition callbacks so the coalesced server END-tick refresh observes the new effect, amplifier replacement, removal, or expiry. Filter out client-side entities. If addon code owns a different callback that runs only after its authoritative state has changed, call `invalidateModifierCache` instead. Provider callbacks themselves remain pure and must never request either refresh.

### Accepted Profile Explanation

`ManaApi.explainManaProfile(player)` returns the immutable server-only explanation retained from the latest profile evaluation accepted by gameplay. It does not scan equipment, invoke a provider, post an event, mutate mana, or send a packet. If the player has not accepted an evaluation yet, it throws `IllegalStateException` instead of performing a speculative calculation.

Use JAWMS `1.4.1` as the minimum if your addon explains profiles that can contain verified empty readiness contributions. This patch fixes the exception on that read path.

The explanation includes the evaluated world tick, gameplay-rules revision, configured bases, numeric aggregation stages, every final profile value, and deterministic source records. Each `ManaContributionExplanation` identifies its stable source ID and kind, optional item and slot identity, one disposition, and a bounded failure category. Only `APPLIED` records expose an accepted `ManaContribution`:

- `APPLIED`: the immutable contribution participated in the accepted arithmetic;
- `EMPTY`: the source was evaluated successfully but contributed nothing;
- `DISABLED`: server rules disabled the relevant provider before invocation;
- `OVERRIDDEN`: a configured or generated item layer won precedence, so the matching item provider was not invoked;
- `INVALID`: the provider returned `null` or an invalid contribution;
- `FAILED`: the provider callback threw an exception.

All contextual providers are represented, including empty and disabled providers. Item providers appear only when their target item occupies an active armor, hand, or available Baubles slot. Unmatched item providers remain visible through `ManaApi.getRegisteredProviders()` but are absent from a player's explanation. Failure records expose only `ManaContributionFailure`; they never expose exception text, stack traces, callbacks, players, items, configuration objects, or other mutable runtime state.

### Contribution Units And Arithmetic

| Contribution | Unit and meaning |
| --- | --- |
| `flatMaximumMana` | Signed whole mana, added to configured base before percentages |
| maximum increase/reduction | Percentage values; increases add together, reductions are independent remaining factors |
| `flatRegeneration` | Signed mana per second, added before percentages |
| regeneration increase/reduction | Percentage values using the same ordering as maximum mana |
| `flatLockoutSeconds` | Signed seconds added to the configured post-cast delay before percentages |
| lockout increase/reduction | Percentage values using the same ordering as maximum mana |
| spell efficiency | Non-negative points, global or per Wizardry element |
| spell-cost multiplier | Strictly positive factor, global or per element; `0.5` halves and `1.5` increases cost by half |
| regeneration permissions | Independent permissions for post-cast delay and continuous casting |

For maximum mana, regeneration, and delay, resolution is:

```text
max(0, configured base + sum(flat))
    * (1 + sum(percentage increases) / 100)
    * product(1 - each percentage reduction / 100)
```

After those factors, maximum mana is floored and bounded to `1..2147483647`. Regeneration is non-negative and measured in mana per second; fractional regeneration accumulates internally while current mana remains whole. Delay is non-negative seconds and is rounded upward only when converted to ticks.

Spell efficiency is not a percentage. With configured efficiency scale `K`, its cost factor is `K / (K + applicable points)`. Global and matching-element cost multipliers multiply independently with that factor and Wizardry's retained contextual cost factor before final upward rounding.

`ManaTooltips.format(contribution)` is an optional server-safe formatter for addon-owned contribution tooltips. Configuration rules can override an API item provider's entire contribution for a stack, and a server operator can disable a registered provider ID, so do not present an API contribution as guaranteed active without considering server rules.

## Client Snapshot

`ClientManaApi.getSnapshot()` returns one immutable `ClientManaSnapshot`. Its classes are safe to load on a dedicated server, where the snapshot remains unavailable; actual rendering belongs behind the addon's physical-client boundary.

Always check `snapshot.isAvailable()` before using its mana values. An available snapshot contains:

- current whole mana;
- effective maximum whole mana;
- effective regeneration in mana per second;
- a known or explicitly unknown snapshot revision.

A known revision identifies an accepted synchronized state and never decreases within one connection. It is not a timestamp, packet age, cast-eligibility flag, remaining lockout, or continuous-cast state. Compare known revisions only within the current connection. Before initial synchronization and after disconnect, the snapshot is unavailable and its revision is unknown.

The configured-flask snapshot follows the same connection lifecycle but belongs to the gameplay-rules publication rather than the per-player mana publication. The two snapshot types can therefore carry different revisions and must not be compared with each other.

## Replacement HUD Lifecycle

JAWMS publishes `ManaHudRenderEvent` on the Forge event bus. This table is part of the API-major-`1` rendering contract.

| Question | Contract |
| --- | --- |
| Physical side | Client only; the public value classes themselves remain dedicated-server-safe |
| Thread | Minecraft render thread |
| Forge phase | `RenderGameOverlayEvent.Chat` |
| Posting gates | A local player exists, the snapshot is available, GUI is visible, and the player is not a spectator |
| Creative | Eligible; `ClientHudContext` provides known or explicitly unknown Creative state |
| Built-in config order | Event is posted before JAWMS checks its built-in `enabled` and hide-when-full settings |
| Parent cancellation | A cancelled parent Forge `Chat` event does not by itself prevent an otherwise eligible JAWMS event |
| Event lifetime | One render callback only; do not retain the event or its context as live game state |
| Disconnect | Snapshot becomes unavailable; no old player's synchronized values remain available |
| Cancellation scope | Suppresses only JAWMS's built-in draw for that callback; it does not affect mana, synchronization, the addon's draw, or later frames |

### Best-Effort Ownership Pattern

Use `LOWEST` priority and `receiveCanceled=false`. If the replacement is disabled, return without touching the event. Once enabled, cancel before applying the replacement's own visibility policy. This prevents JAWMS's built-in bar from appearing when the replacement intentionally hides at full mana, in Creative, or for another addon-specific reason.

This current API example implements an enabled switch, full-mana policy, and Creative policy:

```java
@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
public void renderMana(ManaHudRenderEvent event) {
    if (!replacementEnabled) {
        return;
    }

    event.setCanceled(true);

    ClientManaSnapshot snapshot = event.getSnapshot();
    if (hideWhenFull
            && snapshot.getCurrentMana() >= snapshot.getMaximumMana()) {
        return;
    }

    ClientHudContext context = event.getContext();
    if (hideInCreative
            && context.isCreativeModeKnown()
            && context.isCreativeMode()) {
        return;
    }

    renderReplacement(
            snapshot,
            event.getPartialTicks(),
            event.getScaledWidth(),
            event.getScaledHeight()
    );
}
```

This is best-effort ownership, not a provider-selection system. An earlier subscriber can cancel first, in which case `receiveCanceled=false` skips this subscriber. If two replacements use the same priority, Forge registration order decides which runs first; JAWMS does not define a stable winner.


### Just Some Bars

JAWMS offers the local player's synchronized mana to Just Some Bars (JSB) on the client. JSB ownership suppresses only JAWMS's built-in drawing, not `ManaHudRenderEvent`. Canceling that event does not hide JSB. Give players a way to disable your replacement if they use another mana display.

After a world or player change, wait for an available snapshot before drawing. An unavailable snapshot is not an empty mana pool. A genuine zero is available and should render as zero.

### Rendering-State Responsibilities

The event guarantees the phase and immutable values above, not an undocumented OpenGL entry state. A replacement renderer must:

1. capture every entry state it intends to restore;
2. establish every texture, blend, alpha, depth, lighting, color, active-texture-unit, and matrix state it relies on;
3. balance every matrix push with a pop in `finally`;
4. restore changed state through `GlStateManager` so Minecraft's Java-side cache agrees with actual OpenGL state;
5. restore the default texture unit's binding and enable state, the previous active texture unit, blend function, alpha function, color, and every other state it changed.

Do not use raw `glPushAttrib/glPopAttrib` as the only restoration mechanism: it can restore OpenGL while leaving `GlStateManager`'s cache stale. JAWMS cannot recover from arbitrary rendering-state misuse by another subscriber.

The maintained, executable Java 8 reference is [`CacheSafeReplacementHud`](../src/apiCompatibilityFixture/java/example/jawmsaddon/CacheSafeReplacementHud.java). It is fixture source rather than public API: copy or adapt its pattern; never depend on the fixture class or package. Its `try/finally` guard demonstrates a partially transparent texture, default-texture-unit handling, matrix balance, and cache-consistent restoration.

## Optional Developer Tools

JAWMS `1.6.1` builds a separate `jawms-devtools-1.6.1.jar` for addon-development environments. Install it beside JAWMS `[1.3.0,)` for permission-level-4 state, mutation, provider, accepted-explanation, cache-refresh, or regeneration-lockout diagnostics. Removing the optional tool JAR removes `/jawms-dev`.

The canonical [`docs/COMMANDS.md`](COMMANDS.md) reference distinguishes primary operator commands, optional Developer Tools, contributor-only development fixtures, and API compatibility fixtures. Do not distribute contributor or compatibility fixtures as addon-development tools.

## Testing A HUD Addon

Compile public code for Java 8 and test it in a real Forge 1.12.2 client. A plain JVM test can validate immutable values and listener logic, but it cannot prove that Forge transformed `ManaHudRenderEvent` with its injected cancelable-event behavior. At least one launched Forge test must observe the real callback, call `setCanceled(true)`, and confirm that the built-in JAWMS draw is suppressed while the replacement and adjacent HUD/chat rendering remain correct.

Also test:

- replacement disabled, full-mana hiding, and Creative policy;
- hidden GUI, spectator, unavailable snapshot, disconnect, and reconnect;
- an earlier cancellation and two equal-priority registrations;
- parent `Chat` cancellation coexistence;
- normal and exceptional renderer exit paths;
- dedicated-server startup with public client API classes present but no client linkage;
- resolve the exact `1.6.1` dependency in a clean workspace using its CurseForge file ID.

## Prepared Cast-Cost Participation

The compiled [cast-cost fixture](../src/castCostFixture/java/example/jawmscast/CastCostFixture.java) is a public API example for API 1.7. It registers during pre-initialization with a stable namespaced ID:

```java
ManaApi.registerCastCostParticipant(new ResourceLocation(ID, "resource"), this);
```

The example implements ICastCostParticipant. See its prepare, settlement and release methods together, and the companion [continuous fixture](../src/castCostFixture/java/example/jawmscast/ContinuousCastFixture.java) for terminal handling. These contributor fixtures are synthetic resource owners. Real stamina policy and cooperation remain the responsibility of the relevant provider and consumer addons.

Registration is optional and freezes at load-complete. Duplicate, null, malformed or late registrations fail without replacing a registration. JAWMS calls preparation and settlement in lexicographic order of full namespaced IDs. Return notApplicable() for unrelated attempts, refused("reason_category") to prevent the effect, or accepted(freshReservation) for a protected claim. Prepare does not pay, execute the effect or start payment-related delay.

Each attempt lives on the logical server thread in one synchronous cast frame. Use and attempt IDs are opaque and unsuitable for persistence or authorization. Player and spell references are borrowed for the callback. The stack getter returns a defensive copy. Accepted cost and allocation inputs describe the original attempt, with no provider reevaluation. Formula components are available only when isFormulaAvailable() returns true. Planned payment and the actual receipt serve different purposes. Ordinary nested spell bodies may cast up to 16 live attempts. Casting from callbacks or participating settlement observers is rejected.

A fresh reservation belongs to one attempt. The provider protects it on its ordinary mutation paths until resolution. Administrative overrides that change protected state explicitly invalidate the claim. isValid() is pure and checks the original protected state. settle() returns actual paid, free or invalidated status. Paid amounts use provider-documented units, and free is explicit zero. An invalidated or faulted amount can be unknown. Read isAmountKnown() before interpreting getAmount(). release(reason) closes a claim without payment and is idempotent. It is not a refund.

After an accepted preparation, the effect runs. JAWMS commits and records its local debit before notifying observers, then settles the other claims in participant ID order. An observer can see an earlier provider paid while a later provider has not yet settled. A refused, false or throwing effect releases unresolved claims. Invalidity before effect prevents it. After-effect invalidity or a settlement fault preserves earlier known debits and can leave later amounts unknown. Later ordinary success processing is suppressed when coordination fails. There is no world-effect rollback. Without an applicable participant, the ordinary Wizardry path retains its payment and event order.

For a continuous terminal tick, the last effect happens, its permitted partial debit settles, then the use stops based on that actual settlement. A predicted terminal result does not stop a use by itself. An integer-zero local mana portion can still prepare, run and settle an applicable provider claim. Normal release preserves its ordinary Finish path. The client waits for the matching authoritative close before running its Finish callback. A terminal, refused, invalidated or faulted close suppresses that callback and its local cooldown. Reconnect, session loss, broken callbacks and external writes can invalidate an original claim and are reported at the reached boundary.

onAttemptResolved receives an immutable aggregate receipt as of that callback, with per-participant results. A later callback can fail or invalidate the attempt. Paid receipts remain true, notifications are not replayed, and the final coordinator result can suppress the ordinary success remainder. Do not retry a settlement or invent a refund based on a later failure. Aggregate and per-participant classifications distinguish refusal, free, paid, invalidated and faulted states.

### Operator diagnostics

Set -Djawms.debugCasting=true when starting the logical server to enable detail. It is off by default. Discrete outcomes include player, use, attempt, spell and hand IDs, final status, known local debit and per-participant results. A physical continuous use emits a summary at close, including zero-portion attempts and known and unknown amounts, with up to 16 participant summaries. The omitted-results count identifies additional entries. A separate line preserves the latest omitted refusal, invalidation or terminal provider result. Contract fault warnings are available with detail off. A participant/failure key emits at most once per 200 server ticks. At capacity, additional keys share one throttled warning. The next warning or server shutdown reports suppressed counts. The window table is cleared between server runs. Log fields use IDs, statuses and amounts, with no chat, inventory NBT or provider object dumps.

The fixture command reference describes controls available in the separately built contributor fixtures.
