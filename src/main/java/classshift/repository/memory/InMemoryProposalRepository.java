package classshift.repository.memory;

import classshift.model.Proposal;
import classshift.model.ProposalStatus;
import classshift.repository.ProposalRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public class InMemoryProposalRepository implements ProposalRepository {
    private LinkedHashMap<String, Proposal> entries = new LinkedHashMap<>();

    @Override
    public void save(Proposal proposal) {
        Objects.requireNonNull(proposal, "proposal");
        entries.put(proposal.getId(), proposal);
    }

    @Override
    public Proposal findById(String id) {
        return entries.get(id);
    }

    @Override
    public List<Proposal> findAll() {
        return new ArrayList<>(entries.values());
    }

    @Override
    public List<Proposal> findByStatus(ProposalStatus status) {
        List<Proposal> matches = new ArrayList<>();
        for (Proposal proposal : entries.values()) {
            if (proposal.getStatus() == status) {
                matches.add(proposal);
            }
        }
        return matches;
    }

    @Override
    public List<Proposal> findByCreationDate(LocalDate date) {
        List<Proposal> matches = new ArrayList<>();
        for (Proposal proposal : entries.values()) {
            if (proposal.getDate().equals(date)) {
                matches.add(proposal);
            }
        }
        return matches;
    }
}
