package com.smartestate.dto;

import lombok.Data;

@Data
public class RepairRateRequest {
    private Integer rating;
    private String ratingComment;
}
