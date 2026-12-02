package com.mailook.closet.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.mailook.closet.dao.ClothesDao;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.StorageStatus;

@Service
public class ClosetCandidateService {
    private final ClothesDao clothesDao;

    public ClosetCandidateService(ClothesDao clothesDao) {
        this.clothesDao = clothesDao;
    }

    public List<Clothes> getCandidates(long userId, ClothesCategory category) {
        return clothesDao.findAllByUserId(userId, category, StorageStatus.AVAILABLE);
    }
}
