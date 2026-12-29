package com.dispatchflow;

import com.github.dockerjava.api.command.CreateContainerCmd;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports.Binding;
import java.util.Arrays;
import java.util.List;
import org.testcontainers.core.CreateContainerCmdModifier;

/**
 * Publishes every port of every container Testcontainers creates on the loopback address, as the
 * development stack does (ADR-151). Testcontainers names no address, and Docker then publishes on every
 * network interface. That matters most for Testcontainers' own clean-up container, Ryuk, which has no
 * setting for its address: it holds the Docker socket, and removes the containers and volumes that match
 * the labels any client sends it, without a login (#441).
 *
 * <p>Testcontainers finds this class through {@code META-INF/services}, so a container needs no setup of
 * its own.
 */
public class LoopbackPortPublisher implements CreateContainerCmdModifier {

    private static final String LOOPBACK_ADDRESS = "127.0.0.1";

    /**
     * Moves each published port to the loopback address. The port on this machine stays as it was asked
     * for: any free one, unless the container names one.
     *
     * @param command the command that is about to create a container
     * @return the same command
     */
    @Override
    public CreateContainerCmd modify(CreateContainerCmd command) {
        HostConfig hostConfig = command.getHostConfig();
        List<PortBinding> onLoopback = hostConfig.getPortBindings().getBindings().entrySet().stream()
                .flatMap(published -> Arrays.stream(published.getValue())
                        .map(binding -> new PortBinding(
                                new Binding(LOOPBACK_ADDRESS, binding.getHostPortSpec()), published.getKey())))
                .toList();
        hostConfig.withPortBindings(onLoopback);
        return command;
    }
}
