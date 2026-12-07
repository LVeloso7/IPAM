package com.projeto.ipam.usuario;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RegistroAuditoriaRepository extends JpaRepository<RegistroAuditoria, Long> {

    List<RegistroAuditoria> findTop200ByOrderByOcorridoEmDescIdDesc();
}