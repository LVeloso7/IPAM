package com.projeto.ipam.vlan;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface VlanPadraoRepository extends JpaRepository<VlanPadrao, Long> {

    List<VlanPadrao> findAllByOrderByNumeroAsc();

    boolean existsByNumero(Integer numero);

    boolean existsByNumeroAndIdNot(Integer numero, Long id);
}