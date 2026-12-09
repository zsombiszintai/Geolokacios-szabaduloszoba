package com.cityscape.geoszabaduloszobabackend.mapper;

public interface AbstractMapper<Entity, DTO> {

    public DTO mapDTO(Entity entity);

    public Entity mapEntity(DTO dto);
}
