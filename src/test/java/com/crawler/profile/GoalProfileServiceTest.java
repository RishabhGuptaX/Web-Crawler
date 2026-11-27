package com.crawler.profile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GoalProfileServiceTest {
    @TempDir Path temp;

    @Test void resolvesBuiltInAndCombinedProfiles() throws Exception {
        var service = new GoalProfileService();
        var selected = service.resolve("monitor,extract,audit", temp);
        assertEquals(3, selected.size());
        assertTrue(selected.stream().anyMatch(p -> p.id().equals("monitor")));
    }

    @Test void loadsUserDefinedProfile() throws Exception {
        Files.createDirectories(temp);
        Files.writeString(temp.resolve("research_team.json"), """
                {"id":"research_team","label":"Team research","description":"Shared source collection","modules":["research","monitor"]}
                """);
        var found = new GoalProfileService().resolve("research_team", temp);
        assertEquals(List.of("research", "monitor"), found.get(0).modules());
    }

    @Test void rejectsUnknownModule() {
        assertThrows(IllegalArgumentException.class,
                () -> new GoalProfile("unsafe", "Unsafe", "x", List.of("execute-shell")));
    }
}
