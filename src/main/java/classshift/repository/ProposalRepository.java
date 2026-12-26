package classshift.repository;

import classshift.model.Proposal;
import classshift.model.ProposalStatus;

import java.time.LocalDate;
import java.util.List;

/**
 * Saves new entries or replaces the entry with the same ID. Saving null is rejected.
 * A missing ID returns null. List queries return a new list, empty if nothing matches.
 */
public interface ProposalRepository {
    void save(Proposal proposal);

    Proposal findById(String id);

    List<Proposal> findAll();

    List<Proposal> findByStatus(ProposalStatus status);

    /** Matches the date the proposal was created, regardless of the dates of its changes. */
    List<Proposal> findByCreationDate(LocalDate date);
}
