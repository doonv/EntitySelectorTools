package doonv.entityselectortools.predicate;

import doonv.entityselectortools.EntitySelectorTools;
import doonv.entityselectortools.mixin.accessor.CompositeLootItemConditionAccessor;
import net.minecraft.advancements.predicates.MinMaxBounds;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.storage.loot.predicates.CompositeLootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LocationCheck;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class ConditionTreeWalker {
    private static final ClassValue<Method[]> POSITION_GETTERS = new ClassValue<>() {
        @Override
        protected Method[] computeValue(Class<?> type) {
            try {
                Method[] methods = new Method[]{
                        type.getMethod("x"),
                        type.getMethod("y"),
                        type.getMethod("z")
                };
                for (Method m : methods) {
                    m.setAccessible(true);
                }
                return methods;
            } catch (NoSuchMethodException e) {
                throw new RuntimeException(e);
            }
        }
    };

    public static List<AABB> walk(LootItemCondition condition) {
        List<AABB> boxes = new ArrayList<>();
        //~ if >=26.3 'boxes' -> 'boxes, Collections.newSetFromMap(new IdentityHashMap<>())'
        walk(condition, boxes, Collections.newSetFromMap(new IdentityHashMap<>()));
        return boxes;
    }

    // Since 26.3, composite terms can reference registered predicates and predicate tags, so a datapack
    // can form a cycle (vanilla only warns about it). `visited` holds the conditions already walked, by
    // identity, so revisits are skipped instead of recursing forever.
    //~ if >=26.3 'boxes' -> 'boxes, Set<LootItemCondition> visited'
    private static void walk(LootItemCondition condition, List<AABB> boxes, Set<LootItemCondition> visited) {
        //? if >=26.3
        if (!visited.add(condition)) return;
        switch (condition) {
            case LocationCheck loc -> extract(loc, boxes);
            case CompositeLootItemCondition comp -> {
                var terms = ((CompositeLootItemConditionAccessor) comp).getTerms();
                // Iterating an unbound tag (HolderSet.Named) throws, so check the set itself first.
                //? if >=26.3
                if (!terms.isBound()) return;
                //~ if >=26.3 'LootItemCondition' -> 'Holder<LootItemCondition>'
                for (Holder<LootItemCondition> term : terms) {
                    //? if >=26.3 {
                    if (term.isBound()) walk(term.value(), boxes, visited);
                    //?} else
                    //walk(term, boxes);
                }
            }
            default -> {}
        }
    }

    private static void extract(LocationCheck loc, List<AABB> boxes) {
        loc.predicate().ifPresent(lp -> {
            try {
                Optional<?> pos = lp.position();
                if (pos.isEmpty()) return;
                Method[] getters = POSITION_GETTERS.get(pos.get().getClass());
                MinMaxBounds.Doubles x = (MinMaxBounds.Doubles) getters[0].invoke(pos.get());
                MinMaxBounds.Doubles y = (MinMaxBounds.Doubles) getters[1].invoke(pos.get());
                MinMaxBounds.Doubles z = (MinMaxBounds.Doubles) getters[2].invoke(pos.get());

                if (x.min().isPresent() && x.max().isPresent()
                        && y.min().isPresent() && y.max().isPresent()
                        && z.min().isPresent() && z.max().isPresent()) {
                    Vec3i offset = loc.offset();
                    boxes.add(new AABB(
                            x.min().get() + offset.getX(),
                            y.min().get() + offset.getY(),
                            z.min().get() + offset.getZ(),
                            x.max().get() + offset.getX(),
                            y.max().get() + offset.getY(),
                            z.max().get() + offset.getZ()
                    ));
                }
            } catch (Exception e) {
                EntitySelectorTools.LOGGER.warn("Failed to extract position bounds from LocationCheck", e);
            }
        });
    }
}
