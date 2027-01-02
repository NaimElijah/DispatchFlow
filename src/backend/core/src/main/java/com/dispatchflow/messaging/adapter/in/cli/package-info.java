/**
 * Recipient Messaging's server steps (ADR-130, ADR-131), which a person runs at a prompt or from a
 * runbook once they are built: {@code TurnMessagesOffAfterRestore}, from the restore runbook;
 * {@code RehashOptOuts}, when the key rotates; and Messaging's part of the steps that span every
 * module: the personal-data requests, the company's export and deletion, and the pilot-day export,
 * over Messaging's own personal columns.
 */
@NullMarked
package com.dispatchflow.messaging.adapter.in.cli;

import org.jspecify.annotations.NullMarked;
