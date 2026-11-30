package com.projeto.ipam.vlan;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface VlanRepository extends JpaRepository<Vlan, Long> {

    List<Vlan> findByDominioIdOrderByNumeroAsc(Long dominioId);

    boolean existsByDominioId(Long dominioId);

    boolean existsByDominioIdAndNumero(Long dominioId, Integer numero);

    boolean existsByDominioIdAndNumeroAndIdNot(Long dominioId, Integer numero, Long id);
}