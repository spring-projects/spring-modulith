/*
 * Copyright 2019-2026 the original author or authors.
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
package org.springframework.modulith.core;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import reproducers.gh1924.order.OrderId;
import reproducers.gh1924.order.events.OrderShipped;
import reproducers.gh1924.order.internal.Hidden;

import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestInstance.Lifecycle;
import org.springframework.modulith.core.ApplicationModule.AllowedDependencies;

import com.acme.withatbean.SampleAggregate;
import com.acme.withatbean.TestEvents.JMoleculesAnnotated;
import com.acme.withatbean.TestEvents.JMoleculesAnnotatedInterface;
import com.acme.withatbean.TestEvents.JMoleculesExtendingAnnotatedClass;
import com.acme.withatbean.TestEvents.JMoleculesImplementing;
import com.acme.withatbean.TestEvents.JMoleculesImplementingAnnotatedInterface;
import com.tngtech.archunit.core.domain.JavaClass;

/**
 * Unit tests for {@link ApplicationModule}.
 *
 * @author Oliver Drotbohm
 */
@TestInstance(Lifecycle.PER_CLASS)
class ModuleUnitTest {

	String packageName = "com.acme.withatbean";
	ApplicationModule module = TestUtils.getApplicationModule(packageName);

	@Test
	public void considersExternalSpringBeans() {

		assertThat(module.getSpringBeans()) //
				.flatExtracting(SpringBean::getFullyQualifiedTypeName) //
				.contains(DataSource.class.getName());
	}

	@Test
	void discoversPublishedEvents() {

		var classes = module.getClasses();

		JavaClass jMoleculesAnnotated = classes.getRequiredClass(JMoleculesAnnotated.class);
		JavaClass jMoleculesImplementing = classes.getRequiredClass(JMoleculesImplementing.class);
		JavaClass jMoleculesAnnotatedInterface = classes.getRequiredClass(JMoleculesAnnotatedInterface.class);
		JavaClass jMoleculesImplementingAnnotatedInterface = classes
				.getRequiredClass(JMoleculesImplementingAnnotatedInterface.class);
		JavaClass jMoleculesExtendingAnnotatedClass = classes
				.getRequiredClass(JMoleculesExtendingAnnotatedClass.class);

		List<EventType> events = module.getPublishedEvents();

		assertThat(events.stream().map(EventType::getType)) //
				.containsExactlyInAnyOrder(jMoleculesAnnotated, jMoleculesImplementing, jMoleculesAnnotatedInterface,
						jMoleculesImplementingAnnotatedInterface, jMoleculesExtendingAnnotatedClass);
		assertThat(events.stream().filter(it -> it.getType().equals(jMoleculesAnnotated))) //
				.element(0) //
				.satisfies(it -> {
					assertThat(it.getSources()).isNotEmpty();
				});
	}

	@Test // GH-87
	void usesCapitalizedNameAsDisplayNameByDefault() {
		assertThat(module.getDisplayName()).isEqualTo("Withatbean");
	}

	@Test // GH-157
	void detectsAggregates() {

		assertThat(module.getAggregateRoots())
				.<Class<?>> extracting(JavaClass::reflect)
				.containsExactly(SampleAggregate.class);
	}

	@Test // GH-319
	void containsPackage() {

		assertThat(module.containsPackage(packageName)).isTrue();
		assertThat(module.containsPackage(packageName + ".foo")).isTrue();

		assertThat(module.containsPackage(packageName + "foo")).isFalse();
	}

	@Test // GH-601
	void wildcardedDeclaredDependencyAllowsDependenciesToAllNamedInterfaces() {

		var modules = TestUtils.of("example", "example.ninvalid");

		var module = modules.getModuleByName("ni").orElseThrow();
		var namedInterfaces = module.getNamedInterfaces().namedOnly();
		var dependencies = AllowedDependencies.of(module, "ni :: *", modules);

		assertThat(dependencies.referTo(module, namedInterfaces)).isTrue();
	}

	@Test // GH-1299
	void obtainsDependenciesForCyclicArrangement() {

		var modules = TestUtils.of("example.cycle");

		modules.forEach(it -> {

			assertThat(it.getDependencies(modules, DependencyDepth.ALL).uniqueModules())
					.extracting(ApplicationModule::getIdentifier)
					.contains(it.getIdentifier());
		});
	}

	@Test // GH-2047
	void resolvesSharedBootstrapDependenciesOnlyOnce() {

		var modules = spy(TestUtils.of("reproducers.gh2047"));
		var root = modules.getModuleByName("root").orElseThrow();
		var middle = modules.getModuleByName("middle").orElseThrow();
		var shared = modules.getModuleByName("shared").orElseThrow();
		var leaf = modules.getModuleByName("leaf").orElseThrow();

		assertThat(root.getBootstrapDependencies(modules, DependencyDepth.ALL))
				.containsExactlyInAnyOrder(middle, shared, leaf);

		// Only the shared module depends on the leaf.
		verify(modules).getModuleByType(leaf.getClasses().getRequiredClass(reproducers.gh2047.leaf.Leaf.class));
	}

	@Test // GH-1927
	void doesNotListSharedModuleAsOwnAllowedDependency() {

		var modules = TestUtils.of(reproducers.gh1927.Application.class);
		var shared = modules.getModuleByName("shared").orElseThrow();

		assertThat(shared.getAllowedDependencies(modules)).isEmpty();

		assertThatExceptionOfType(Violations.class) //
				.isThrownBy(modules::verify) //
				.satisfies(ex -> {
					assertThat(ex.getMessages()).anySatisfy(message -> assertThat(message).contains("Allowed targets: none"));
				});
	}

	@Test // GH-1924
	void allowsAccessToEverythingExposedViaDoubleAsterisk() {

		var modules = TestUtils.of(reproducers.gh1924.Application.class);

		var inventory = modules.getModuleByName("inventory").orElseThrow();
		var order = modules.getModuleByName("order").orElseThrow();

		var allowed = inventory.getAllowedDependencies(modules);

		assertThat(allowed.referTo(order, order.getNamedInterfaces())).isTrue();
		assertThat(allowed.isAllowedDependency(OrderId.class)).isTrue();
		assertThat(allowed.isAllowedDependency(OrderShipped.class)).isTrue();
		assertThat(allowed.isAllowedDependency(Hidden.class)).isFalse();
	}
}
