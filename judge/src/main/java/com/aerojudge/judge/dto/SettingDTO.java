package com.aerojudge.judge.dto;

public class SettingDTO {
    //Leave these as defaults for AeroJudge devices
    private int judge_id = 1;
    private int line_number = 1;
    private int score_poll_timeout = 2; //seconds
    private int score_timeout = 10; //seconds
    private String language = "en";
    
    public SettingDTO() {
    }
    
    public int getLine_number() {
        return line_number;
    }
    public void setLine_number(int line_number) {
        this.line_number = line_number;
    }

    public int getJudge_id() {
        return judge_id;
    }
    public void setJudge_id(int judge_id) {
        this.judge_id = judge_id;
    }

    public int getScore_poll_timeout() {
        return score_poll_timeout;
    }
    public void setScore_poll_timeout(int score_poll_timeout) {
        this.score_poll_timeout = score_poll_timeout;
    }

    public int getScore_timeout() {
        return score_timeout;
    }
    public void setScore_timeout(int score_timeout) {
        this.score_timeout = score_timeout;
    }

    public String getLanguage() {
        return language;
    }
    public void setLanguage(String language) {
        this.language = language;
    }

}
