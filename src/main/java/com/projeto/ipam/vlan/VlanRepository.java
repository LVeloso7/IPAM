package com.projeto.ipam.vlan;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VlanRepository extends JpaRepository<Vlan, Long> {

    List<Vlan> findByDominioIdOrderByNumeroAsc(Long dominioId);

    boolean existsByDominioId(Long dominioId);

    boolean existsByDominioIdAndNumero(Long dominioId, Integer numero);

    boolean existsByDominioIdAndNumeroAndIdNot(Long dominioId, Integer numero, Long id);

    // JOIN FETCH traz o domínio na mesma consulta: 1 SELECT em vez de 1 + N.
    @Query("SELECT v FROM Vlan v JOIN FETCH v.dominio d ORDER BY d.nome, v.numero")
    List<Vlan> listarTodasComDominio();

    @Query(value = """
            SELECT v.numero AS numero, v.nome AS nome,
                   CAST(s.cidr AS text) AS cidr, d.nome AS dominioUsuario
            FROM vlan v
            JOIN sub_rede s ON s.vlan_id = v.id
            JOIN dominio d ON d.id = s.dominio_id
            WHERE v.dominio_id = :dominioId AND s.dominio_id <> :dominioId
            ORDER BY v.numero, d.nome, s.cidr
            """, nativeQuery = true)
    List<VlanUsadaPorOutro> listarUsadasPorOutrosDominios(@Param("dominioId") Long dominioId);
}