package com.projeto.ipam.usuario;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.projeto.ipam.seguranca.Perfil;

import jakarta.persistence.LockModeType;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    Optional<Usuario> findByLogin(String login);

    List<Usuario> findAllByOrderByLoginAsc();

    boolean existsByPerfilAndAtivoTrue(Perfil perfil);

    // Cria o usuário se ainda não existir. Devolve 1 se criou e 0 se outra requisição criou antes.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO usuario (login, perfil) VALUES (:login, :perfil)
            ON CONFLICT (login) DO NOTHING
            """, nativeQuery = true)
    int inserirSeAusente(@Param("login") String login, @Param("perfil") String perfil);

    // Bloqueia os administradores ativos até o fim da transação, sempre na mesma ordem.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Usuario u WHERE u.perfil = com.projeto.ipam.seguranca.Perfil.ADMINISTRACAO "
            + "AND u.ativo = true ORDER BY u.id")
    List<Usuario> bloquearAdministradoresAtivos();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Usuario u WHERE u.id = :id")
    Optional<Usuario> bloquearPorId(@Param("id") Long id);
}