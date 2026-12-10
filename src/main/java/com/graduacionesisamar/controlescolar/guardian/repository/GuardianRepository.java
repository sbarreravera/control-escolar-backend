package com.graduacionesisamar.controlescolar.guardian.repository;

import com.graduacionesisamar.controlescolar.guardian.entity.Guardian;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Provides database operations for guardians.
 */
public interface GuardianRepository extends JpaRepository<Guardian, Long> {

    List<Guardian> findAllBySchool_IdOrderByFullNameAsc(Long schoolId);

    List<Guardian> findAllBySchool_IdAndIdInOrderByFullNameAsc(
            Long schoolId,
            List<Long> ids
    );

    Optional<Guardian> findBySchool_IdAndExternalReferenceIgnoreCase(
            Long schoolId,
            String externalReference
    );

    boolean existsBySchool_IdAndExternalReferenceIgnoreCase(
            Long schoolId,
            String externalReference
    );

    List<Guardian> findAllBySchool_IdAndEmailIgnoreCase(
            Long schoolId,
            String email
    );

    List<Guardian> findAllBySchool_IdAndPhone(
            Long schoolId,
            String phone
    );

    @Query("""
            SELECT g FROM Guardian g
            WHERE g.school.id = :schoolId
              AND (:active IS NULL OR g.active = :active)
              AND (
                ((:cycleId IS NULL AND :groupId IS NULL) AND
                  (:search = '' OR LOWER(g.fullName) LIKE CONCAT('%', :search, '%')))
                OR EXISTS (
                  SELECT link FROM StudentGuardian link
                  JOIN link.student s
                  LEFT JOIN s.schoolGroup sg
                  LEFT JOIN sg.academicCycle ac
                  WHERE link.guardian.id = g.id AND s.school.id = :schoolId
                    AND (:cycleId IS NULL OR ac.id = :cycleId)
                    AND (:groupId IS NULL OR sg.id = :groupId)
                    AND (:search = '' OR LOWER(g.fullName) LIKE CONCAT('%', :search, '%')
                      OR LOWER(s.enrollmentNumber) LIKE CONCAT('%', :search, '%')
                      OR LOWER(CONCAT(CONCAT(s.firstName, ' '), s.lastName)) LIKE CONCAT('%', :search, '%')
                      OR LOWER(CONCAT(CONCAT(s.lastName, ' '), s.firstName)) LIKE CONCAT('%', :search, '%'))
                )
              )
            """)
    org.springframework.data.domain.Page<Guardian> searchDirectory(
            @Param("schoolId") Long schoolId, @Param("search") String search,
            @Param("cycleId") Long cycleId, @Param("groupId") Long groupId,
            @Param("active") Boolean active, org.springframework.data.domain.Pageable pageable);

    /**
     * Finds distinct guardians related to active students in one cycle.
     */
    @Query("""
            SELECT DISTINCT guardian
            FROM StudentGuardian link
            JOIN link.guardian guardian
            JOIN link.student student
            JOIN student.schoolGroup schoolGroup
            JOIN schoolGroup.academicCycle academicCycle
            WHERE guardian.school.id = :schoolId
              AND student.school.id = :schoolId
              AND student.active = true
              AND academicCycle.id = :academicCycleId
              AND (:schoolGroupId IS NULL OR schoolGroup.id = :schoolGroupId)
              AND (:gradeName = '' OR LOWER(schoolGroup.gradeName) = :gradeName)
              AND (
                  :contact = 'ALL'
                  OR :contact = 'MISSING'
                     AND (guardian.phone IS NULL OR TRIM(guardian.phone) = '')
                     AND (guardian.email IS NULL OR TRIM(guardian.email) = '')
                  OR :contact = 'AVAILABLE'
                     AND (guardian.phone IS NOT NULL AND TRIM(guardian.phone) <> ''
                          OR guardian.email IS NOT NULL AND TRIM(guardian.email) <> '')
              )
              AND (
                  :search = ''
                  OR LOWER(guardian.fullName) LIKE CONCAT('%', :search, '%')
                  OR LOWER(COALESCE(guardian.externalReference, ''))
                     LIKE CONCAT('%', :search, '%')
                  OR LOWER(COALESCE(guardian.phone, ''))
                     LIKE CONCAT('%', :search, '%')
                  OR LOWER(COALESCE(guardian.email, ''))
                     LIKE CONCAT('%', :search, '%')
                  OR LOWER(student.enrollmentNumber)
                     LIKE CONCAT('%', :search, '%')
                  OR LOWER(CONCAT(CONCAT(student.firstName, ' '), student.lastName))
                     LIKE CONCAT('%', :search, '%')
              )
            ORDER BY guardian.fullName, guardian.id
            """)
    List<Guardian> findForActivation(
            @Param("schoolId") Long schoolId,
            @Param("academicCycleId") Long academicCycleId,
            @Param("schoolGroupId") Long schoolGroupId,
            @Param("gradeName") String gradeName,
            @Param("contact") String contact,
            @Param("search") String search
    );
}
