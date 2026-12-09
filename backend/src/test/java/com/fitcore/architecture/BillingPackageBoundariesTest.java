package com.fitcore.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fitcore.service.AbonamentService;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.spi.ToolProvider;
import org.junit.jupiter.api.Test;

class BillingPackageBoundariesTest {
    @Test
    void serviceStripeAndSecurityDoNotParticipateInPackageCycles() throws Exception {
        String classes = Path.of(AbonamentService.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        var buffer = new StringWriter();
        var output = new PrintWriter(buffer);
        var jdeps = ToolProvider.findFirst("jdeps").orElseThrow();
        assertEquals(0, jdeps.run(output, output, "-verbose:package", "-filter:none", "--ignore-missing-deps", classes),
                buffer::toString);

        var edge = Pattern.compile("^\\s*(com\\.fitcore\\.[\\w.]+)\\s+->\\s+(com\\.fitcore\\.[\\w.]+)\\s", Pattern.MULTILINE);
        var matches = edge.matcher(buffer.toString());
        Map<String, Set<String>> dependencies = new HashMap<>();
        while (matches.find()) {
            String source = matches.group(1);
            String target = matches.group(2);
            if (!source.equals(target)) dependencies.computeIfAbsent(source, ignored -> new HashSet<>()).add(target);
        }

        for (String root : List.of("com.fitcore.service", "com.fitcore.stripe", "com.fitcore.security")) {
            assertTrue(dependencies.containsKey(root), "jdeps must analyze " + root);
            var pending = new ArrayDeque<>(dependencies.get(root));
            var reachable = new HashSet<String>();
            while (!pending.isEmpty()) {
                String next = pending.remove();
                if (reachable.add(next)) pending.addAll(dependencies.getOrDefault(next, Set.of()));
            }
            assertFalse(reachable.contains(root), () -> root + " is reachable through its own dependencies: " + reachable);
        }
    }
}
