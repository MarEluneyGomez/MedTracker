package com.medtracker.medtracker.repository;

import com.medtracker.medtracker.model.User;
import jakarta.persistence.Column;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

// Con el repositorio simulado las consultas no se ejecutan: se controla su texto
// y el mapeo de las columnas del aviso
class DoctorRequestPushQueryTest {

    private static final String CANDIDATES = "select u from User u where u.deletedAt is null "
            + "and u.fcmToken is not null and length(trim(u.fcmToken)) > 0 "
            + "and ((u.doctorRequestStatus = :approved and u.role = :doctor) "
            + "or (u.doctorRequestStatus = :rejected and u.role = :patient)) "
            + "and (u.doctorRequestNotifiedStatus is distinct from u.doctorRequestStatus "
            + "or u.doctorRequestNotifiedFor is distinct from u.doctorRequestedAt) ";
    private static final String ORDER = "order by u.doctorRequestedAt asc, u.id asc";

    private static String query(String name) {
        Method method = Arrays.stream(UserRepository.class.getMethods())
                .filter(found -> found.getName().equals(name))
                .findFirst().orElseThrow();
        return method.getAnnotation(Query.class).value().replaceAll("\\s+", " ").trim();
    }

    @Test
    void theCandidateQueryRequiresTokenCoherentRoleAndAPendingPair() {
        assertThat(query("findDoctorRequestPushCandidates")).isEqualTo(CANDIDATES + ORDER);
    }

    @Test
    void theLimitedQueryOnlyAddsTheUserIds() {
        assertThat(query("findDoctorRequestPushCandidatesForUsers"))
                .isEqualTo(CANDIDATES + "and u.id in :userIds " + ORDER);
    }

    @Test
    void theClaimIsConditionalOnTheRowAndThePreviousMarks() {
        assertThat(query("claimDoctorRequestPush")).isEqualTo(
                "update User u set u.doctorRequestNotifiedStatus = :status, u.doctorRequestNotifiedFor = :requestedAt "
                        + "where u.id = :id and u.deletedAt is null and u.role = :role "
                        + "and u.doctorRequestStatus = :status and u.doctorRequestedAt = :requestedAt "
                        + "and u.doctorRequestNotifiedStatus is not distinct from :previousStatus "
                        + "and u.doctorRequestNotifiedFor is not distinct from :previousFor");
    }

    @Test
    void theRestoreOnlyUndoesItsOwnMarks() {
        assertThat(query("restoreDoctorRequestPush")).isEqualTo(
                "update User u set u.doctorRequestNotifiedStatus = :previousStatus, "
                        + "u.doctorRequestNotifiedFor = :previousFor "
                        + "where u.id = :id and u.doctorRequestNotifiedStatus = :status "
                        + "and u.doctorRequestNotifiedFor = :requestedAt");
    }

    @Test
    void savingTheEntityNeverWritesTheMarks() throws NoSuchFieldException {
        for (String field : new String[] {"doctorRequestNotifiedStatus", "doctorRequestNotifiedFor"}) {
            Column column = User.class.getDeclaredField(field).getAnnotation(Column.class);
            assertThat(column.insertable()).isFalse();
            assertThat(column.updatable()).isFalse();
        }
    }
}
