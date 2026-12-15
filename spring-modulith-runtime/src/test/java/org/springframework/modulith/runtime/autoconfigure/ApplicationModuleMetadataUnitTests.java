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
package org.springframework.modulith.runtime.autoconfigure;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.modulith.core.ApplicationModuleIdentifier;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;


/**
 * Unit tests for {@link ApplicationModuleMetadata}.
 *
 * @author Cosmin Anghel
 */
public class ApplicationModuleMetadataUnitTests {


    private static ApplicationModuleMetadata fromJson(String json) {

        var resource = new ByteArrayResource(
                json.getBytes(StandardCharsets.UTF_8));

        return ApplicationModuleMetadata.of(resource);
    }


    @Test
        // GH-1545
    void returnsTopLevelIdentifiers() {

        var metadata = fromJson("""
                {
                    "orders": {
                        "nested": ["payments"]
                    },
                    "payments": {
                        "parent": "orders",
                        "nested": []
                    },
                    "students": {
                        "nested": []
                    }
                }
                """);

        assertThat(metadata.getTopLevelIdentifiers())
                .containsExactlyInAnyOrder(
                        ApplicationModuleIdentifier.of("orders"),
                        ApplicationModuleIdentifier.of("students"));
    }

    @Test
        // GH-1545
    void handlesEmptyMetadata() {

        var metadata = fromJson("{}");

        assertThat(metadata.getTopLevelIdentifiers())
                .isEmpty();

    }

    @Test
        // GH-1545
    void returnsEmptyIdentifiersWithoutMetadata() {

        var resource = mock(Resource.class);

        when(resource.exists()).thenReturn(false);

        var metadata = ApplicationModuleMetadata.of(resource);

        assertThat(metadata.isPresent()).isFalse();
        assertThat(metadata.getTopLevelIdentifiers()).isEmpty();
    }

    @Test
        // GH-1545
    void supportsIdentifiersContainingDots() {

        var metadata = fromJson("""
                {
                    "orders.service": {
                        "nested": []
                    },
                    "students": {
                        "nested": ["students.attendance"]
                    },
                    "students.attendance": {
                        "parent": "students",
                        "nested": []
                    }
                }
                """);

        assertThat(metadata.getTopLevelIdentifiers())
                .containsExactlyInAnyOrder(ApplicationModuleIdentifier.of("orders.service"),
                        ApplicationModuleIdentifier.of("students"));
    }

    @Test
        // GH-1545
    void supportsIdentifiersContainingSpecialCharacters() {

        var metadata = fromJson("""
                {
                    "customer's-orders": {
                        "nested": []
                    },
                    "students": {
                        "nested": []
                    }
                }
                """);

        assertThat(metadata.getTopLevelIdentifiers())
                .containsExactlyInAnyOrder(ApplicationModuleIdentifier.of("customer's-orders"),
                        ApplicationModuleIdentifier.of("students"));
    }

}
