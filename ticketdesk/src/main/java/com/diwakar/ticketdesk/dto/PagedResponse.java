package com.diwakar.ticketdesk.dto;

import java.util.List;

// One page of results, plus the numbers a client needs to build "next / previous" buttons.
public class PagedResponse<T> {

    private final List<T> content;
    private final int page;              // page number, starting at 0
    private final int size;              // items per page
    private final long totalElements;    // items in ALL pages
    private final int totalPages;
    private final boolean last;          // true when this is the final page

    public PagedResponse(List<T> content, int page, int size, long totalElements, int totalPages, boolean last) {
        this.content = content;
        this.page = page;
        this.size = size;
        this.totalElements = totalElements;
        this.totalPages = totalPages;
        this.last = last;
    }

    public List<T> getContent() {
        return content;
    }

    public int getPage() {
        return page;
    }

    public int getSize() {
        return size;
    }

    public long getTotalElements() {
        return totalElements;
    }

    public int getTotalPages() {
        return totalPages;
    }

    public boolean isLast() {
        return last;
    }
}
