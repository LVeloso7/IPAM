package com.projeto.ipam.vlan;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface VlanRepository extends JpaRepository<Vlan, Long> {

    List<Vlan> findByDominioIdOrderByNumeroAsc(Long dominioId);

    boolean existsByDominioId(Long dominioId);

    boolean existsByDominioIdAndNumero(Long dominioId, Integer numero);

    boolean existsByDominioIdAndNumeroAndIdNot(Long dominioId, Integer numero, Long id);

    // JOIN FETCH traz o domínio na mesma consulta: 1 SELECT em vez de 1 + N.
    @Query("SELECT v FROM Vlan v JOIN FETCH v.dominio d ORDER BY d.nome, v.numero")
    List<Vlan> listarTodasComDominio();
}