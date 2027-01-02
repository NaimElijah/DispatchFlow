package com.dispatchflow.shared.adapter.out.optimizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.json.JsonMapper;

/**
 * The examples that {@code contracts/optimization-api/v1} gives for {@code POST /v1/solve}, as JSON,
 * for the tests that hold the core's side to them (NFR-162). The optimizer's tests read the same ones,
 * so an example both sides assert on is where the two meet without either running the other.
 *
 * <p>It finds the contract from the core's folder, which Maven's Surefire names in {@value
 * #MAVEN_BASEDIR}, so it holds whatever folder the build starts in. A missing example fails the test
 * that asks for it, naming the key.
 */
public final class OptimizationApiExamples {

    /** The system property Surefire sets to the module's folder. */
    private static final String MAVEN_BASEDIR = "basedir";

    private static final String CONTRACT_FROM_THE_CORE = "../../../contracts/optimization-api/v1/openapi.yaml";
    private static final JsonMapper PLAIN_MAPPER = new JsonMapper();

    private OptimizationApiExamples() {}

    /**
     * The names of the request's examples.
     *
     * @return the names
     * @throws IOException when the contract can't be read
     */
    static Set<String> requestNames() throws IOException {
        return requests().keySet();
    }

    /**
     * One of the request's examples.
     *
     * @param name its name in the contract
     * @return the request's JSON
     * @throws IOException when the contract can't be read
     */
    public static String request(String name) throws IOException {
        return toJson(valueAt(requests(), name, "value"));
    }

    /**
     * The names of the 200 answer's examples.
     *
     * @return the names
     * @throws IOException when the contract can't be read
     */
    static Set<String> answerNames() throws IOException {
        return answers().keySet();
    }

    /**
     * One of the 200 answer's examples.
     *
     * @param name its name in the contract
     * @return the answer's JSON
     * @throws IOException when the contract can't be read
     */
    static String answer(String name) throws IOException {
        return toJson(valueAt(answers(), name, "value"));
    }

    /**
     * The one example of a status that answers a Problem.
     *
     * @param status the status, such as {@code 422}
     * @return the Problem's JSON
     * @throws IOException when the contract can't be read
     */
    static String problem(String status) throws IOException {
        return toJson(valueAt(solveOperation(), "responses", status, "content", "application/problem+json", "example"));
    }

    private static Map<String, Object> requests() throws IOException {
        return valueAt(solveOperation(), "requestBody", "content", "application/json", "examples");
    }

    private static Map<String, Object> answers() throws IOException {
        return valueAt(solveOperation(), "responses", "200", "content", "application/json", "examples");
    }

    private static Map<String, Object> solveOperation() throws IOException {
        try (Reader contract = Files.newBufferedReader(contract(), StandardCharsets.UTF_8)) {
            Map<String, Object> document = new Yaml().load(contract);
            return valueAt(document, "paths", "/v1/solve", "post");
        }
    }

    /** The contract's file, found from the core's folder as Maven names it. */
    private static Path contract() {
        String basedir = System.getProperty(MAVEN_BASEDIR);
        assertThat(basedir)
                .as(
                        "the system property %s, which Maven's Surefire sets to src/backend/core; outside Maven, set it"
                                + " to that folder",
                        MAVEN_BASEDIR)
                .isNotNull();
        Path contract = Path.of(basedir).resolve(CONTRACT_FROM_THE_CORE).normalize();
        assertThat(contract)
                .as("the optimization API's contract, %s from %s", CONTRACT_FROM_THE_CORE, basedir)
                .isRegularFile();
        return contract;
    }

    /** The value at a path of keys in the contract's YAML, which the tests' own constants name. */
    @SuppressWarnings("unchecked") // YAML maps are untyped; each key the tests name holds a map.
    private static <T> T valueAt(Map<String, Object> node, String... keys) {
        Object value = node;
        for (String key : keys) {
            assertThat(value).as("the contract's %s", key).isInstanceOf(Map.class);
            value = ((Map<String, Object>) value).get(key);
            assertThat(value).as("the contract's %s", key).isNotNull();
        }
        return (T) value;
    }

    /**
     * Writes a value read from the YAML as JSON, with a plain mapper rather than the client's,
     * because the tests check the client's mapper against this JSON.
     */
    private static String toJson(Object yamlValue) {
        return PLAIN_MAPPER.writeValueAsString(yamlValue);
    }
}
