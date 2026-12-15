/*
 * Copyright 2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.modulith.runtime.flyway;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.modulith.core.ApplicationModuleIdentifier;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.*;


/**
 * Unit tests for {@link MigrationFilter}.
 *
 * @author Cosmin Anghel
 */
@ExtendWith(MockitoExtension.class)
class MigrationFilterUnitTests {

    @Mock
    Flyway flyway;
    @Mock
    Supplier<Set<ApplicationModuleIdentifier>> topLevelIdentifiers;

    @Test
    void rejectsNullStrategy() {

        assertThatIllegalArgumentException()
                .isThrownBy(() -> MigrationFilter.forStrategy(null, topLevelIdentifiers))
                .withMessage("FlywayStrategy must not be null!");

        verifyNoInteractions(topLevelIdentifiers);
    }

    @Test
    void rejectsNullSupplier() {

        assertThatIllegalArgumentException()
                .isThrownBy(() -> MigrationFilter.forStrategy(FlywayStrategy.ALL, null))
                .withMessage("Top-level identifiers supplier must not be null!");
    }

    @Test
    void allStrategyDoesNotAccessModules() {

        var filter = MigrationFilter.forStrategy(FlywayStrategy.ALL, topLevelIdentifiers);

        assertThat(filter).isSameAs(MigrationFilter.USE_ALL);

        assertThat(filter.shouldMigrate(
                ApplicationModuleIdentifier.of("order"), flyway
        )).isTrue();

        verifyNoInteractions(topLevelIdentifiers);
    }

    @Test
    void topLevelStrategyIncludesRoot() {

        var filter = MigrationFilter.forStrategy(FlywayStrategy.TOP_LEVEL, topLevelIdentifiers);

        assertThat(filter.shouldMigrate(
                SpringModulithFlywayMigrationStrategy.ROOT,flyway
        )).isTrue();

        verifyNoInteractions(topLevelIdentifiers);
    }

    @Test
    void topLevelStrategyIncludesModuleWithoutParent() {
        var orders = ApplicationModuleIdentifier.of("orders");
        var filter = MigrationFilter.forStrategy(FlywayStrategy.TOP_LEVEL,topLevelIdentifiers);
        when(topLevelIdentifiers.get())
                .thenReturn(Set.of(orders));
        assertThat(filter.shouldMigrate(
                orders,flyway
        )).isTrue();

        verify(topLevelIdentifiers,times(1))
                .get();
    }


    @Test
    void topLevelStrategyExcludesNestedModule(){
        var orders = ApplicationModuleIdentifier.of("orders");
        var payments = ApplicationModuleIdentifier.of("orders.payments");
        var filter = MigrationFilter.forStrategy(FlywayStrategy.TOP_LEVEL,topLevelIdentifiers);
        when(topLevelIdentifiers.get()).thenReturn(Set.of(orders));
        assertThat(filter.shouldMigrate(
                payments,flyway
        )).isFalse();

        verify(topLevelIdentifiers,times(1)).get();
    }

    @Test
    void topLevelStrategyExcludesUnknownModule() {
        var orders = ApplicationModuleIdentifier.of("orders");
        var unknown = ApplicationModuleIdentifier.of("unknown");
        var filter = MigrationFilter.forStrategy(FlywayStrategy.TOP_LEVEL, topLevelIdentifiers);
        when(topLevelIdentifiers.get()).thenReturn(Set.of(orders));
        assertThat(filter.shouldMigrate(
                unknown,flyway
        )).isFalse();

        verify(topLevelIdentifiers,times(1)).get();
    }

    @Test
    void rejectsNullExcludedModules(){
        assertThatIllegalArgumentException()
                .isThrownBy(() -> MigrationFilter.excludeModules(null)
                ).withMessage("Excluded modules must not be null!");
    }

    @Test
    void excludesConfiguredModules() {

        var orders = ApplicationModuleIdentifier.of("orders");
        var filter = MigrationFilter.excludeModules(Set.of(orders));

        assertThat(filter.shouldMigrate(orders, flyway)).isFalse();
    }

    @Test
    void includesNonExcludedModules() {
        var orders = ApplicationModuleIdentifier.of("orders");
        var students = ApplicationModuleIdentifier.of("students");
        var filter = MigrationFilter.excludeModules(Set.of(students));

        assertThat(filter.shouldMigrate(orders,flyway))
                .isTrue();
    }

    @Test
    void includesAllModulesWhenExclusionsAreEmpty() {
        var orders = ApplicationModuleIdentifier.of("orders");
        var filter = MigrationFilter.excludeModules(Set.of());

        assertThat(filter.shouldMigrate(orders,flyway))
                .isTrue();
    }

    @Test
    void doesNotReflectChangesToOriginalSet() {

        var orders = ApplicationModuleIdentifier.of("orders");
        var excludedModules = new HashSet<>(Set.of(orders));
        var filter = MigrationFilter.excludeModules(excludedModules);

        assertThat(filter.shouldMigrate(orders,flyway))
                .isFalse();

        excludedModules.clear();

        assertThat(filter.shouldMigrate(orders,flyway))
                .isFalse();
    }

}
