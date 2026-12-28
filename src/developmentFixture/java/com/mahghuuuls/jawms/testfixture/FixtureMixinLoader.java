package com.mahghuuuls.jawms.testfixture;

import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.Collections;
import java.util.List;

/** Only the development source set supplies this loader and its config. */
public final class FixtureMixinLoader implements ILateMixinLoader {
    @Override
    public List<String> getMixinConfigs() {
        return Boolean.getBoolean("jawms.enableTestCommands")
                ? Collections.singletonList("mixins.jawms-perfectionist-fixture.json")
                : Collections.emptyList();
    }
}
