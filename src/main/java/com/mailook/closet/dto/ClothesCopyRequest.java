package com.mailook.closet.dto;

import java.util.List;

public record ClothesCopyRequest(List<ClothesPieceCreateRequest> pieces) {
}
