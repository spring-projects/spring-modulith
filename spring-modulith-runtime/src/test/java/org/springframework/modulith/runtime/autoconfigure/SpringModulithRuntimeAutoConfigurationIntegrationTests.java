/*
 * Copyright 2022-2026 the original author or authors.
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
package org.springframework.modulith.runtime.autoconfigure;

import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

import example.moduleA.ModuleAType;
import example.moduleA.SampleTestClass;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import flywayexample.FlywayTestApplication;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.BeanInstantiationException;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.modulith.ApplicationModuleInitializer;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModuleIdentifier;
import org.springframework.modulith.core.ApplicationModuleIdentifiers;
import org.springframework.modulith.core.util.ApplicationModulesExporter;
import org.springframework.modulith.runtime.ApplicationModulesRuntime;
import org.springframework.modulith.runtime.ApplicationRuntime;
import org.springframework.modulith.runtime.autoconfigure.SpringModulithRuntimeAutoConfiguration.ApplicationModulesBootstrap;
import org.springframework.modulith.runtime.autoconfigure.SpringModulithRuntimeAutoConfiguration.RuntimeApplicationModuleVerifier;
import org.springframework.modulith.runtime.flyway.FlywayStrategy;
import org.springframework.modulith.runtime.flyway.MigrationFilter;
import org.springframework.modulith.runtime.flyway.SpringModulithFlywayMigrationStrategy;
import org.springframework.modulith.test.ModuleTestExecution;

import com.tngtech.archunit.core.importer.ClassFileImporter;import java.util.List;

import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

/**
 * Integration test for {@link SpringModulithRuntimeAutoConfiguration}.
 *
 * @author Oliver Drotbohm
 * @author Michael Weirauch
 * @author Cosmin Anghel
 */
class SpringModulithRuntimeAutoConfigurationIntegrationTests {

	@SpringBootApplication
	static class SampleApp {}

	InitializationTracker tracker = new InitializationTracker();

	ApplicationContextRunner runner = new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(SpringModulithRuntimeAutoConfiguration.class))
			.withBean(InitializationTracker.class, () -> tracker);

	ClassLoader withoutMetadata = new FilteredClassLoader(
			new ClassPathResource(ApplicationModulesExporter.DEFAULT_LOCATION));

	@Test // GH-87
	void bootstrapRegistersRuntimeInstances() {

		runner.withUserConfiguration(SampleApp.class)
				.run(context -> {
					assertThat(context).hasSingleBean(ApplicationRuntime.class);
					assertThat(context).hasSingleBean(ApplicationModulesRuntime.class);
				});
	}

	@Test // GH-160
	void missingArchUnitRuntimeDependencyEscalatesOnContextStartup() {

		runner.withUserConfiguration(SampleApp.class)
				.withClassLoader(new FilteredClassLoader(ClassFileImporter.class))
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure().getCause())
							.isInstanceOf(BeanInstantiationException.class)
							.cause().isInstanceOf(MissingRuntimeDependency.class);
				});
	}

	@Test // GH-375
	void registersIntializerInvokerIfInitializersPresent() {

		var unlisted = new ModuleAType();
		var listed = new SampleInitializer();

		var runner = this.runner.withUserConfiguration(SampleApp.class)
				.withBean(ModuleAType.class, () -> unlisted)
				.withBean(SampleInitializer.class, () -> listed);

		runner.run(context -> {

			assertThat(context).hasSingleBean(PrecomputedApplicationModuleInitializerInvoker.class);

			context.publishEvent(mock(ApplicationStartedEvent.class));

			// Initializer invoked
			assertThat(unlisted.initialized).isNotNull();
			assertThat(listed.initialized).isNotNull();
			assertThat(listed.initialized).isBefore(unlisted.initialized);

			tracker.assertBeanNotInitialized(ApplicationModulesRuntime.class);
		});

		runner.withClassLoader(withoutMetadata)
				.run(context -> {

					assertThat(context).hasSingleBean(DefaultApplicationModuleInitializerInvoker.class);

					context.publishEvent(mock(ApplicationStartedEvent.class));

					tracker.assertBeanInitialized(ApplicationModulesRuntime.class);
				});
	}

	@Test // GH-375
	void doesNotRegisterIntializerInvokerIfInitializersPresent() {

		runner.run(context -> {

			assertThat(context).doesNotHaveBean(ApplicationModuleInitializerInvoker.class);

			tracker.assertBeanNotInitialized(ApplicationModulesRuntime.class);
		});
	}

	@Test // GH-1066
	void registersApplicationModuleIdentifiersWithoutInstantiatingApplicationModulesIfMetadataPresent() {

		runner.run(context -> {

			tracker.assertBeanNotInitialized(ApplicationModulesRuntime.class);
			assertThat(context).hasSingleBean(ApplicationModuleIdentifiers.class);

			assertThat(context.getBean(ApplicationModuleIdentifiers.class))
					.extracting(ApplicationModuleIdentifier::toString)
					.containsExactly("a", "b", "c");
		});

		runner.withUserConfiguration(SampleApp.class)
				.withClassLoader(withoutMetadata)
				.run(context -> {

					tracker.assertBeanInitialized(ApplicationModulesRuntime.class);
					assertThat(context).hasSingleBean(ApplicationModuleIdentifiers.class);

					assertThat(context.getBean(ApplicationModuleIdentifiers.class)).isEmpty();
				});
	}

	@Test // GH-1287
	void doesNotActivateVerifyingListenerByDefault() {

		runner.run(context -> {
			assertThat(context).hasSingleBean(SpringModulithRuntimeProperties.class);
			assertThat(context).doesNotHaveBean(RuntimeApplicationModuleVerifier.class);
			tracker.assertBeanNotInitialized(ApplicationModulesBootstrap.class);
		});
	}

	@Test // GH-1287
	void registersVerifyingApplicationListenerIfConfigured() {

		runner.withUserConfiguration(SampleApp.class)
				.withPropertyValues("spring.modulith.runtime.verification-enabled=true")
				.run(context -> {
					assertThat(context).hasSingleBean(RuntimeApplicationModuleVerifier.class);
					tracker.assertBeanInitialized(ApplicationModulesBootstrap.class);
				});
	}

	@Test // GH-1067
	void filtersFlywayModulesIfTestExecutionPresent() {

		runner.withBean(ModuleTestExecution.class, ModuleTestExecution.of(SampleTestClass.class))
				.run(context -> {

					assertThat(context).hasSingleBean(ModuleTestExecution.class);

					var execution = context.getBean(ModuleTestExecution.class);

					assertThat(execution.getModules())
							.extracting(ApplicationModule::getIdentifier)
							.extracting(ApplicationModuleIdentifier::toString)
							.containsExactly("moduleA", "moduleB");

					assertThat(execution.isIncludedInExecution(ApplicationModuleIdentifier.of("moduleA"))).isTrue();
					assertThat(execution.isIncludedInExecution(ApplicationModuleIdentifier.of("moduleB"))).isFalse();
				});
	}

    @Test // GH-1545
    void defaultsToAllFlywayModulesWithoutExclusions() {

        runner.run(context -> {

            var properties = context.getBean(SpringModulithRuntimeProperties.class);

            assertThat(properties.getFlywayStrategy()).isEqualTo(FlywayStrategy.ALL);
            assertThat(properties.getFlywaySkip()).isEmpty();
        });
    }

    @Test // GH-1545
    void bindsFlywayStrategyAndExcludedModules() {

        runner.withPropertyValues(
                        "spring.modulith.runtime.flyway-strategy=top-level",
                        "spring.modulith.runtime.flyway-skip=email,notifications")
                .run(context -> {

                    var properties = context.getBean(SpringModulithRuntimeProperties.class);

                    assertThat(properties.getFlywayStrategy()).isEqualTo(FlywayStrategy.TOP_LEVEL);
                    assertThat(properties.getFlywaySkip()).containsExactlyInAnyOrder("email", "notifications");
                });
    }

    @Test // GH-1545
    void registersFlywayMigrationStrategyWhenEnabled() {

        runner.withPropertyValues(
                        "spring.modulith.runtime.flyway-enabled=true")
                .run(context -> {

                    assertThat(context)
                            .hasSingleBean(SpringModulithFlywayMigrationStrategy.class);

                    tracker.assertBeanNotInitialized(ApplicationModulesRuntime.class);
                });
    }

    @Test // GH-1545
    void doesNotRegisterFlywayMigrationStrategyByDefault() {

        runner.run(context -> {

            assertThat(context)
                    .doesNotHaveBean(SpringModulithFlywayMigrationStrategy.class);
        });
    }

    @Test // GH-1545
    void migratesAllModulesByDefault() {

        runner.withPropertyValues(
                        "spring.modulith.runtime.flyway-enabled=true")
                .run(context -> {

                    var strategy = context.getBean(
                            SpringModulithFlywayMigrationStrategy.class);

                    var tables = migrateAndGetTables(strategy);

                   assertThat(tables)
                           .contains("module_a_marker","module_b_marker");
                });
    }

    @Test // GH-1545
    void appliesConfiguredFlywayExclusions() {

        runner.withPropertyValues(
                "spring.modulith.runtime.flyway-enabled=true",
                "spring.modulith.runtime.flyway-skip=b"
        ).run(context -> {
            var strategy = context.getBean(
                    SpringModulithFlywayMigrationStrategy.class);

            var tables = migrateAndGetTables(strategy);

            assertThat(tables)
                    .contains("module_a_marker","flyway_schema_history_a")
                    .doesNotContain("module_b_marker","flyway_schema_history_b");
        });
    }

    @Test // GH-1545
    void migratesOnlyTopLevelModulesWithMetadata() {

        runner.withPropertyValues(
                        "spring.modulith.runtime.flyway-enabled=true",
                        "spring.modulith.runtime.flyway-strategy=top-level")
                .run(context -> {

                    var strategy = context.getBean(
                            SpringModulithFlywayMigrationStrategy.class);

                    var tables = migrateAndGetTables(strategy);

                    assertThat(tables)
                            .contains("module_a_marker","flyway_schema_history_a")
                            .doesNotContain("module_b_marker","flyway_schema_history_b");

                    tracker.assertBeanNotInitialized(ApplicationModulesRuntime.class);
                });
    }

    @Test // GH-1545
    void combinesConfiguredFlywayStrategyAndExclusions() {

        runner.withPropertyValues(
                        "spring.modulith.runtime.flyway-enabled=true",
                        "spring.modulith.runtime.flyway-strategy=top-level",
                        "spring.modulith.runtime.flyway-skip=a")
                .run(context -> {

                    var strategy = context.getBean(
                            SpringModulithFlywayMigrationStrategy.class);

                    var tables = migrateAndGetTables(strategy);

                    assertThat(tables)
                            .contains(
                                    "module_c_marker",
                                    "flyway_schema_history_c")
                            .doesNotContain(
                                    "module_a_marker",
                                    "module_b_marker",
                                    "flyway_schema_history_a",
                                    "flyway_schema_history_b");

                    tracker.assertBeanNotInitialized(ApplicationModulesRuntime.class);
                });
    }

    @Test // GH-1545
    void combinesConfiguredExclusionsWithCustomMigrationFilter() {

        runner.withPropertyValues(
                        "spring.modulith.runtime.flyway-enabled=true",
                        "spring.modulith.runtime.flyway-skip=b")
                .withBean(MigrationFilter.class,
                        () -> (identifier, flyway) ->
                                !identifier.equals(ApplicationModuleIdentifier.of("a")))
                .run(context -> {

                    var strategy = context.getBean(
                            SpringModulithFlywayMigrationStrategy.class);

                    var tables = migrateAndGetTables(strategy);

                    assertThat(tables)
                            .contains(
                                    "module_c_marker",
                                    "flyway_schema_history_c")
                            .doesNotContain(
                                    "module_a_marker",
                                    "module_b_marker",
                                    "flyway_schema_history_a",
                                    "flyway_schema_history_b");

                    tracker.assertBeanNotInitialized(ApplicationModulesRuntime.class);
                });
    }

    @Test // GH-1545
    void migratesOnlyTopLevelModulesWithoutMetadata() {

        runner.withUserConfiguration(FlywayTestApplication.class)
                .withClassLoader(withoutMetadata)
                .withPropertyValues(
                        "spring.modulith.runtime.flyway-enabled=true",
                        "spring.modulith.runtime.flyway-strategy=top-level")
                .run(context -> {

                    var identifiers = context.getBean(
                            ApplicationModuleIdentifiers.class);

                    assertThat(identifiers)
                            .extracting(ApplicationModuleIdentifier::toString)
                            .containsExactlyInAnyOrder("a", "b");

                    var strategy = context.getBean(
                            SpringModulithFlywayMigrationStrategy.class);

                    var tables = migrateAndGetTables(strategy);

                    assertThat(tables)
                            .contains(
                                    "module_a_marker",
                                    "flyway_schema_history_a")
                            .doesNotContain(
                                    "module_b_marker",
                                    "flyway_schema_history_b");

                    tracker.assertBeanInitialized(ApplicationModulesRuntime.class);
                });
    }


    private static List<String> migrateAndGetTables(
            SpringModulithFlywayMigrationStrategy strategy) {

        var database = new EmbeddedDatabaseBuilder()
                .generateUniqueName(true)
                .setType(EmbeddedDatabaseType.H2)
                .build();

        try {

            var flyway = Flyway.configure()
                    .dataSource(database)
                    .locations("classpath:db/flyway-strategy")
                    .load();

            strategy.migrate(flyway);

            return new JdbcTemplate(database).queryForList(
                    "SELECT LOWER(TABLE_NAME) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = 'PUBLIC'",
                    String.class);

        } finally {
            database.shutdown();
        }
    }

	static class InitializationTracker implements BeanPostProcessor, BeanFactoryAware {

		private final Map<String, Class<?>> initializedBeans = new HashMap<>();
		private ListableBeanFactory beanFactory;

		/*
		 * (non-Javadoc)
		 * @see org.springframework.beans.factory.BeanFactoryAware#setBeanFactory(org.springframework.beans.factory.BeanFactory)
		 */
		@Override
		public void setBeanFactory(BeanFactory beanFactory) throws BeansException {
			this.beanFactory = (ListableBeanFactory) beanFactory;
		}

		/*
		 * (non-Javadoc)
		 * @see org.springframework.beans.factory.config.BeanPostProcessor#postProcessBeforeInitialization(java.lang.Object, java.lang.String)
		 */
		@Override
		public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {

			initializedBeans.put(beanName, AopUtils.getTargetClass(bean));

			return bean;
		}

		public void assertBeanInitialized(Class<?> type) {
			assertThat(initializedBeans).containsValue(type);
		}

		public void assertBeanNotInitialized(Class<?> type) {

			var names = beanFactory.getBeanNamesForType(type);

			assertThat(names).isNotEmpty();
			assertThat(initializedBeans).doesNotContainKeys(names);
		}
	}

	static class SampleInitializer implements ApplicationModuleInitializer {

		LocalDateTime initialized;

		@Override
		public void initialize() {
			this.initialized = LocalDateTime.now();
		}
	}
}
