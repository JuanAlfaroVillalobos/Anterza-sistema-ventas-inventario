package pe.com.anterza.gestion.ventas.inventario.dao;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.com.anterza.gestion.ventas.inventario.modelo.Compra;

public interface CompraDAO extends JpaRepository<Compra, Integer> {

}