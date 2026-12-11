package com.projeto.ipam.exclusao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RegistroExclusaoRepository extends JpaRepository<RegistroExclusao, Long> {

    List<RegistroExclusao> findTop200ByOrderByOcorridoEmDescIdDesc();
}