/*
 * Copyright 2023-2026 the original author or authors.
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

import example.ni.RootType;
import example.ni.nested.b.InNestedB;
import example.ni.nested.b.first.InNestedBFirst;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ApplicationModules}.
 *
 * @author Oliver Drotbohm
 * @author Gabriel Hall
 */
class ApplicationModulesUnitTests {

	ApplicationModules modules = TestUtils.of("example", "example.ninvalid", "example.cycle..");

	@Test // GH 578
	void discoversComplexModuleArrangement() {

		assertThat(modules)
				.extracting(ApplicationModule::getIdentifier)
				.extracting(Object::toString)
				.containsExactlyInAnyOrder(
						"invalid",
						"customId",
						"entrypoint",
						"metani",
						"ni",
						"ni.nested",
						"ni.nested.b.first",
						"secondCustomized",
						"springbean");
	}

	@Test // GH 578
	void detectsModuleNesting() {

		var ni = modules.getModuleByName("ni").orElseThrow();
		var nested = modules.getModuleByName("ni.nested").orElseThrow();
		var inner = modules.getModuleByName("ni.nested.b.first").orElseThrow();

		assertThat(inner.getParentModule(modules)).hasValue(nested);
		assertThat(nested.getParentModule(modules)).hasValue(ni);
		assertThat(ni.getParentModule(modules)).isEmpty();

		assertThat(ni.getDirectlyNestedModules(modules))
				.extracting(ApplicationModule::getIdentifier)
				.extracting(Object::toString)
				.containsExactlyInAnyOrder("ni.nested");

		assertThat(ni.getNestedModules(modules))
				.extracting(ApplicationModule::getIdentifier)
				.extracting(Object::toString)
				.containsExactlyInAnyOrder("ni.nested", "ni.nested.b.first", "secondCustomized");
	}

	@Test // GH 578
	void detectsInvalidReferenceToNestedModule() {

		var violations = modules.detectViolations();
		var messages = violations.getMessages();

		assertThat(messages)
				.hasSize(3)
				.satisfiesExactlyInAnyOrder(
						it -> assertThat(it).contains("Invalid", "'invalid'", "'ni.nested'"),
						it -> assertThat(it).contains("Invalid", "'invalid'", "'ni.nested.b.first'"),
						it -> assertThat(it).contains("Invalid", "'ni'", "'ni.nested.b.first'"));
	}

	@Test // GH-1192
	void findsTypeBySimpleName() {

		assertThat(modules.getModuleByName("ni")).hasValueSatisfying(it -> {
			assertThat(it.contains("RootType")).isTrue();
		});
	}

	@Test // GH-2052
	void looksUpTypesInInnermostModuleOnly() {

		var ni = modules.getModuleByName("ni").orElseThrow();
		var nested = modules.getModuleByName("ni.nested").orElseThrow();
		var inner = modules.getModuleByName("ni.nested.b.first").orElseThrow();
		var innerType = inner.getClasses().getRequiredClass(InNestedBFirst.class);

		assertThat(innerType.isEquivalentTo(InNestedBFirst.class)).isTrue();
		assertThatIllegalArgumentException()
				.isThrownBy(() -> nested.getClasses().getRequiredClass(InNestedBFirst.class))
				.withMessage("No JavaClass found for type %s!", InNestedBFirst.class);

		assertThat(modules.getModuleByType(innerType)).hasValue(inner);
		assertThat(modules.getModuleByType(InNestedBFirst.class)).hasValue(inner);
		assertThat(modules.getModuleByType(InNestedBFirst.class.getName())).hasValue(inner);
		assertThat(nested.contains(innerType)).isFalse();
		assertThat(ni.contains(InNestedBFirst.class)).isFalse();

		assertThat(modules.getModuleByType(InNestedB.class)).hasValue(nested);
		assertThat(modules.getModuleByType(RootType.class)).hasValue(ni);

		assertThat(modules.contains(ApplicationModules.class)).isFalse();
		assertThat(modules.getModuleByType(ApplicationModules.class)).isEmpty();
		assertThat(modules.getModuleByType(ApplicationModules.class.getName())).isEmpty();
	}
}
