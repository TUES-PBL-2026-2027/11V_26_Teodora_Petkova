# Reconstructing ClassShift objects in Phase 8

Read each proposal and its changes consistently. Write the proposal and its
nonempty list of changes in a single transaction. Use zero-based list positions
and read with `ORDER BY position`. SQL prevents duplicate positions and repeated
targets within a proposal. Java must ensure the list is nonempty.

1. Load the weekly lesson by `original_lesson_id` with its periods ordered by
   number. Construct `AffectedLesson` from that lesson, `original_date` and
   `LessonPriority.valueOf(priority)`. The creation date is independent of the
   occurrence date. The same lesson on another date is a different occurrence.
2. Call `ChangeItem.cancel(affected)`, `ChangeItem.move(affected, date, room, start)`
   or `ChangeItem.substitute(affected, teacher, date, room, start)`. Resolve
   destination references and construct the starting `Period` only where needed.
   MOVE inherits the lesson teacher. Both destination blocks have the original
   lesson's duration. Only SUBSTITUTE stores a destination teacher.
3. Construct `Proposal(id, creationDate, changes)`. Leave PENDING unchanged.
   For APPROVED call `approve()` once on the new object. For REJECTED call
   `reject()` once. Never call the approval service during loading.
4. Resolve the student by school email and construct `Notification(id, proposal, student)`.
   Leave PENDING unchanged. For SENT call `markAsSent()` and for FAILED call
   `markAsFailed()` on the new object. Loading must not generate, save or deliver
   notifications. Message text is generated from the changes for the student's class.
5. For teacher availability, load the parent by teacher and ISO weekday first.
   A missing parent means no entry. An existing parent with no child rows maps
   to an empty period list. Save the parent and its periods in one transaction.

## JDBC writes and retries

`JdbcProposalRepository.save` inserts the parent and ordered changes in one
transaction. An existing row is locked before checking its contents. A pending
draft can be replaced while pending. A decision must keep the original creation
date and changes. Repeating an identical decision is safe. A failed change write
rolls back the parent and all changes, including any previous draft deletion.

The approval service commits the decision before generating notifications.
Each notification is a separate write. If generation fails, retry
`NotificationService.generatePending(proposalId)`. It skips existing recipients,
including SENT and FAILED entries. The unique proposal and student pair also
prevents duplicate rows. A notification ID keeps its original recipient and
proposal. Final statuses cannot be reversed. Reading the joined rows restores
local object state without sending messages or triggering the approval service.

## Integrity boundaries

The change trigger checks source-dependent construction rules when a change is
written. Scheduling, current availability and approval decisions stay in Java.
There are no historical snapshots. Editing a referenced weekly lesson or its
periods later can change the meaning of existing proposals and notifications,
or prevent reconstruction (for example after a weekday or duration change).
For any proposal status, JdbcLessonRepository.save rejects changes to the weekday,
teacher, subject, class, room or periods of a referenced lesson. Saving the same
values again is a no-op. To keep the reference check valid until commit, each
lesson save takes a PostgreSQL SHARE lock on proposal_changes. This temporarily
blocks writes to that table, including changes concerning other lessons.
Direct SQL edits bypass this repository protection. There is no timetable versioning.
Missing periods and invalid lesson blocks fail on load.

The current approval workflow assumes one administrator acting sequentially.
Concurrent approval will need a transaction with coordinated locking or
serializable isolation and retries across fresh validation and persistence.
Locking only the selected proposal cannot protect against competing alternatives.
