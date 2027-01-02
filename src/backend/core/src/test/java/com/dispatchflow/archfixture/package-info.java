/**
 * Small classes that break or keep an architecture rule on purpose, so that the tests under {@code
 * com.dispatchflow.architecture} can show what their rules flag and what they allow. The package
 * mirrors the production layout one level down ({@code archfixture.<module>.domain}, {@code
 * archfixture.shared}), so a rule built for the root {@code com.dispatchflow.archfixture} sees it
 * as a codebase of its own. These classes live in the test tree, so the production import never
 * includes them.
 */
package com.dispatchflow.archfixture;
