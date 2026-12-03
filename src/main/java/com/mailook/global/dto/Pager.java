package com.mailook.global.dto;

import java.util.stream.IntStream;

import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

import lombok.Data;

@Data 
public class Pager {
	private static final int MAX_ROWS_PER_PAGE = 50;

	private int totalRows;		//전체 행수(페이징 대상이되는 행의 수)
	private int totalPageNo;	//전체 페이지 수
	private int totalGroupNo;	//전체 그룹 수
	private int startPageNo;	//그룹의 시작 페이스 번호
	private int endPageNo;		//그룹의 끝 페이지 번호
	private int[] pageArray;	//startPageNo ~ endPageNo 배열
	private int pageNo;			//현재 페이지 번호
	private int pagesPerGroup;	//그룹당 페이지 수
	private int groupNo;		//현재 그룹 번호
	private int rowsPerPage;	//페이지당 행 수 
	private int startRowNo;		//페이지의 시작 행 번호(1, ..., n)
	private int startRowIndex;	//페이지의 시작 행 인덱스(0, ..., n-1) for mysql
	private int endRowNo;		//페이지의 마지막 행 번호
	private int endRowIndex;	//페이지의 마지막 행 인덱스

	public Pager(int rowsPerPage, int pagesPerGroup, int totalRows, int pageNo) {
		if (pageNo < 1 || pagesPerGroup < 1 || rowsPerPage < 1 || rowsPerPage > MAX_ROWS_PER_PAGE) {
			throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "페이지와 개수를 확인해 주세요.", null);
		}
		long skip = (long) (pageNo - 1) * rowsPerPage;
		if (skip > Integer.MAX_VALUE) {
			throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "페이지와 개수를 확인해 주세요.", null);
		}

		this.rowsPerPage = rowsPerPage;
		this.pagesPerGroup = pagesPerGroup;
		this.totalRows = totalRows;
		this.pageNo = pageNo;

		if (totalRows == 0) {
			totalPageNo = 0;
			totalGroupNo = 0;
			groupNo = 0;
			startPageNo = 0;
			endPageNo = 0;
			pageArray = new int[0];
			startRowNo = 0;
			startRowIndex = 0;
			endRowNo = 0;
			endRowIndex = 0;
			return;
		}

		totalPageNo = totalRows / rowsPerPage;
		if(totalRows % rowsPerPage != 0) totalPageNo++;
		
		totalGroupNo = totalPageNo / pagesPerGroup;
		if(totalPageNo % pagesPerGroup != 0) totalGroupNo++;
		
		groupNo = (pageNo - 1) / pagesPerGroup + 1;
		
		startPageNo = (groupNo-1) * pagesPerGroup + 1;
		
		endPageNo = startPageNo + pagesPerGroup - 1;
		if(groupNo == totalGroupNo) endPageNo = totalPageNo;
		
		pageArray = IntStream.rangeClosed(startPageNo, endPageNo).toArray();
		
		startRowNo = (pageNo - 1) * rowsPerPage + 1;
		startRowIndex = startRowNo - 1;
		endRowNo = pageNo * rowsPerPage;
		endRowIndex = endRowNo - 1; 
	}
}
