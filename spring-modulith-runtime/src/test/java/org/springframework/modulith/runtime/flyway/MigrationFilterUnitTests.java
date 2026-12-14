package org.springframework.modulith.runtime.flyway;/*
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

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModuleIdentifier;
import org.springframework.modulith.core.ApplicationModules;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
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
    Supplier<ApplicationModules> modules;

    @Test
    void rejectsNullStrategy() {

        assertThatIllegalArgumentException()
                .isThrownBy(() -> MigrationFilter.forStrategy(null, modules))
                .withMessage("FlywayStrategy must not be null!");

        verifyNoInteractions(modules);
    }

    @Test
    void rejectsNullSupplier() {

        assertThatIllegalArgumentException()
                .isThrownBy(() -> MigrationFilter.forStrategy(FlywayStrategy.ALL, null))
                .withMessage("ApplicationModules supplier must not be null!");
    }

    @Test
    void allStrategyDoesNotAccessModules() {

        var filter = MigrationFilter.forStrategy(FlywayStrategy.ALL, modules);

        assertThat(filter).isSameAs(MigrationFilter.USE_ALL);

        assertThat(filter.shouldMigrate(
                ApplicationModuleIdentifier.of("order"), flyway
        )).isTrue();

        verifyNoInteractions(modules);
    }

    @Test
    void topLevelStrategyIncludesRoot() {

        var filter = MigrationFilter.forStrategy(FlywayStrategy.TOP_LEVEL, modules);

        assertThat(filter.shouldMigrate(
                SpringModulithFlywayMigrationStrategy.ROOT,flyway
        )).isTrue();

        verifyNoInteractions(modules);
    }

    @Test
    void topLevelStrategyIncludesModuleWithoutParent() {
        var filter = MigrationFilter.forStrategy(FlywayStrategy.TOP_LEVEL,modules);
        var applicationModules = mock(ApplicationModules.class);
        var module = mock(ApplicationModule.class);

        when(modules.get()).thenReturn(applicationModules);
        when(applicationModules.getModuleByName("orders"))
                .thenReturn(Optional.of(module));

        when(applicationModules.getParentOf(module))
                .thenReturn(Optional.empty());

        assertThat(filter.shouldMigrate(
                ApplicationModuleIdentifier.of("orders"),flyway
        )).isTrue();

        verify(modules,times(1))
                .get();
    }


    @Test
    void topLevelStrategyExcludesNestedModule(){
        var filter = MigrationFilter.forStrategy(FlywayStrategy.TOP_LEVEL,modules);
        var applicationModules = mock(ApplicationModules.class);
        var module = mock(ApplicationModule.class);
        var parentModule = mock(ApplicationModule.class);

        when(modules.get())
                .thenReturn(applicationModules);

        when(applicationModules.getModuleByName("orders"))
                .thenReturn(Optional.of(module));

        when(applicationModules.getParentOf(module))
                .thenReturn(Optional.of(parentModule));


        assertThat(filter.shouldMigrate(
                ApplicationModuleIdentifier.of("orders"),flyway
        )).isFalse();

        verify(modules,times(1)).get();
    }

    @Test
    void topLevelStrategyExcludesUnknownModule() {

        var filter = MigrationFilter.forStrategy(FlywayStrategy.TOP_LEVEL, modules);
        var applicationModules = mock(ApplicationModules.class);

        when(modules.get())
                .thenReturn(applicationModules);

        when(applicationModules.getModuleByName("orders"))
                .thenReturn(Optional.empty());

        assertThat(filter.shouldMigrate(
                ApplicationModuleIdentifier.of("orders"),flyway
        )).isFalse();

        verify(applicationModules, never()).getParentOf(any());
        verify(modules,times(1)).get();
    }

    @Test
    void rejectsNullExcludedModules(){
        assertThatIllegalArgumentException()
                .isThrownBy(() -> MigrationFilter.excludeModules(null)
                ).withMessage("Excluded modules must not be null!");;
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
