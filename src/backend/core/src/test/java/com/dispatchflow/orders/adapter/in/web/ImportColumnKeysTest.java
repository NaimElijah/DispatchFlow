package com.dispatchflow.orders.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.domain.ImportColumn;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Checks that the contract lists every import column's key, in {@link ImportColumn}'s order. A
 * row's error names its column by one, and a row's {@code cellTexts} are looked up by them
 * (FR-420), but the generated types hold only a string, so a column the contract doesn't list would
 * reach the screen unnamed.
 */
class ImportColumnKeysTest {

    /** The system property Surefire sets to the module's folder. */
    private static final String MAVEN_BASEDIR = "basedir";

    private static final String CONTRACT_FROM_THE_CORE = "../../../contracts/client-api/v1/openapi.yaml";
    private static final Pattern KEY = Pattern.compile("`([A-Z][A-Z_]*)`");

    @Test
    void GivenTheContract_WhenItsImportColumnKeysAreRead_ThenTheyAreTheCoresColumnsInOrder() throws IOException {
        String description = rowErrorDescription();
        String listed =
                description.substring(description.indexOf("`column` is"), description.indexOf("`refusal` is one of"));

        List<String> keys =
                KEY.matcher(listed).results().map(MatchResult::group).toList();

        assertThat(keys)
                .containsExactlyElementsOf(Arrays.stream(ImportColumn.values())
                        .map(column -> "`" + column.name() + "`")
                        .toList());
    }

    private static String rowErrorDescription() throws IOException {
        Path contract = Path.of(System.getProperty(MAVEN_BASEDIR, ""), CONTRACT_FROM_THE_CORE);
        Object at = new Yaml().load(Files.readString(contract));
        for (String key : List.of("components", "schemas", "OrderImportRowError", "description")) {
            at = ((Map<?, ?>) at).get(key);
        }
        return (String) at;
    }
}
