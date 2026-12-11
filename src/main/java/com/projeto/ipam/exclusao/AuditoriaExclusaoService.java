package com.projeto.ipam.exclusao;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.comum.Textos;

@Service
@Transactional(readOnly = true)
public class AuditoriaExclusaoService {

    private final RegistroExclusaoRepository repository;

    public AuditoriaExclusaoService(RegistroExclusaoRepository repository) {
        this.repository = repository;
    }

    // MANDATORY: só roda dentro da transação da própria exclusão. Se a exclusão
    // falhar, o registro é desfeito junto; se o registro falhar, a exclusão também.
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(String autor, TipoExclusao tipo, String identificacao,
                          String detalhes, String motivo) {
        repository.save(new RegistroExclusao(autor, tipo, identificacao, detalhes, Textos.normalizar(motivo)));
    }

    public List<RegistroExclusaoResponse> listar() {
        return repository.findTop200ByOrderByOcorridoEmDescIdDesc().stream()
                .map(RegistroExclusaoResponse::de)
                .toList();
    }
}