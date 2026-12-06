package pl.pwr.transit.tickets.web.dto;

import pl.pwr.transit.users.entity.SearchHistory;

import java.time.Instant;

public record SearchEntryResponse(
        String id,
        String query,
        Instant searchedAt
) {
    public static SearchEntryResponse from(SearchHistory entry) {
        return new SearchEntryResponse(
                String.valueOf(entry.getId()),
                entry.getQuery(),
                entry.getSearchedAt()
        );
    }
}
