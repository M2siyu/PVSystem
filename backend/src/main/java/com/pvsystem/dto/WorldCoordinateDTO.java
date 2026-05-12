package com.pvsystem.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class WorldCoordinateDTO {

    private Long configId;

    private Double pixelX;
    private Double pixelY;

    private Double worldXMm;
    private Double worldYMm;
    private Double worldZMm;

    private String worldCoordinateUnit;
}
